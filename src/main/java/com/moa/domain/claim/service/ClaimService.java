package com.moa.domain.claim.service;

import com.moa.domain.claim.entity.Claim;
import com.moa.domain.claim.entity.PurchaseQuota;
import com.moa.domain.claim.repository.ClaimRepository;
import com.moa.domain.claim.repository.PurchaseQuotaRepository;
import com.moa.domain.comment.dto.OrderCandidate;
import com.moa.domain.comment.entity.Comment;
import com.moa.domain.comment.repository.CommentRepository;
import com.moa.domain.post.entity.PostStatus;
import com.moa.domain.post.entity.Product;
import com.moa.domain.post.entity.ProductStatus;
import com.moa.domain.post.repository.ProductRepository;
import com.moa.domain.post.repository.SalePostRepository;
import com.moa.domain.user.entity.User;
import com.moa.domain.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ClaimService {

    private static final Pageable FIRST_ONLY = PageRequest.of(0, 1);
    // 후보 조회에서 "1을 빼고 볼 사람"이 없을 때 넘기는 값. id는 1부터라 아무와도 같지 않다
    private static final long NO_USER = 0L;

    private final ClaimRepository claimRepository;
    private final PurchaseQuotaRepository purchaseQuotaRepository;
    private final ProductRepository productRepository;
    private final CommentRepository commentRepository;
    private final SalePostRepository salePostRepository;
    private final UserRepository userRepository;

    // 아래 두 메서드는 부르는 쪽이 이미 product 행을 FOR UPDATE로 잡고 있어야 한다. 그래서 새 트랜잭션을 열지 않고 꼭 이어받는다.
    // 순서: product(이미 잠금) -> purchase_quota(acquireQuota) -> 댓글 INSERT(부르는 쪽) -> claim INSERT, product UPDATE(win).
    // 기다릴 수 있는 락을 댓글 INSERT 전에 다 잡아서, 댓글이 id를 받은 뒤 커밋까지 기다림이 없다 (피드 afterId 누락 방지).
    // quota를 못 얻으면 상품을 건드리지 않아서, 당첨 못 할 사람이 상품을 막지 않는다 (04 테스트 계획 Q-02)
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean acquireQuota(Product lockedProduct, Long postId, Long buyerId) {
        if (lockedProduct.getStatus() != ProductStatus.ON_SALE) {
            return false;
        }
        return tryIncreaseQuota(postId, buyerId);
    }

    // acquireQuota가 true일 때만 부른다
    @Transactional(propagation = Propagation.MANDATORY)
    public Claim win(Product lockedProduct, Comment comment, User buyer, LocalDateTime now) {
        Claim claim = claimRepository.save(Claim.won(lockedProduct, comment, buyer, now));
        if (productRepository.reserve(lockedProduct.getId(), claim.getId()) != 1) {
            // 락을 잡았는데도 실패하면 상품 상태가 어긋난 것. 예외로 claim과 quota까지 모두 롤백한다
            throw new IllegalStateException("상품 " + lockedProduct.getId() + "의 진행 중 당첨을 연결하지 못함");
        }
        return claim;
    }

    // claim이 확정 없이 끝난 뒤(입금 안 됨, 만료) 부르는 승계 하나 (06 문서 AC-9). 부르는 쪽이 product 행을 잡고 claim을
    // 조건부 UPDATE로 끝낸 상태여야 한다. 승계된 claim을 돌려준다.
    //
    // 큰 흐름:
    // 1. 글이 열려 있으면 그 상품의 ORDER 댓글을 id 순서로 하나씩 후보로 본다
    // 2. 후보가 구매 한도 한 칸을 얻으면 새 당첨(새 5분)을 만들고 끝
    // 3. 못 얻으면(그 사이 5개가 참) 다음 후보
    // 4. 후보가 없거나 글이 닫혔으면 상품을 판매 중으로 되돌린다 (AC-14, AC-17)
    // 어느 경우든 끝난 구매자의 한 칸은 꼭 한 번 돌려준다
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Claim> releaseEndedClaim(Long lockedProductId, Long postId, Long endedClaimId, Long endedBuyerId,
            LocalDateTime now) {
        // 아직 quota를 돌려받지 않은 끝난 구매자. 돌려주면 null
        Long returningBuyerId = endedBuyerId;
        boolean open = isOpen(postId);
        long afterId = 0;
        while (open) {
            long excluded = returningBuyerId == null ? NO_USER : returningBuyerId;
            List<OrderCandidate> candidates = commentRepository.findOrderCandidates(lockedProductId, postId, afterId,
                    excluded, PurchaseQuota.MAX_ACTIVE_COUNT, FIRST_ONLY);
            if (candidates.isEmpty()) {
                break;
            }
            OrderCandidate candidate = candidates.get(0);
            // quota 두 행(끝난 구매자, 후보)은 user_id 작은 순서로 잡는다. 엇갈린 두 승계가 서로를 기다리지 않게 (notes 5번).
            // 같은 사람이면 먼저 돌려받고 다시 얻는다 (Q-2 A)
            if (returningBuyerId != null && returningBuyerId <= candidate.userId()) {
                returnQuota(postId, returningBuyerId, endedClaimId);
                returningBuyerId = null;
            }
            if (tryIncreaseQuota(postId, candidate.userId())) {
                if (returningBuyerId != null) {
                    returnQuota(postId, returningBuyerId, endedClaimId);
                }
                return Optional.of(handOver(lockedProductId, endedClaimId, candidate, now));
            }
            // 락 없이 고른 사이에 다른 상품 당첨으로 5개가 찼다. 다음 후보를 본다 (D-13).
            // 이 드문 경우에만 뒤 후보의 quota를 작은 user_id 순서가 아니게 잡을 수 있다
            afterId = candidate.commentId();
        }
        if (returningBuyerId != null) {
            returnQuota(postId, returningBuyerId, endedClaimId);
        }
        releaseProduct(lockedProductId, endedClaimId);
        return Optional.empty();
    }

    // 닫힌 글은 진행 중 당첨만 끝까지 가고 승계는 멈춘다 (03 문서 Q-2 A)
    private boolean isOpen(Long postId) {
        return salePostRepository.findStatusById(postId).filter(PostStatus.OPEN::equals).isPresent();
    }

    // 구매 한도(글 하나에 5개)에서 한 칸 얻기. 행이 없으면 0으로 먼저 만들고, 조건부 UPDATE가 1행이면 얻은 것
    private boolean tryIncreaseQuota(Long postId, Long buyerId) {
        purchaseQuotaRepository.createIfAbsent(postId, buyerId);
        return purchaseQuotaRepository.increase(postId, buyerId, PurchaseQuota.MAX_ACTIVE_COUNT) == 1;
    }

    // 끝난 당첨의 한 칸 돌려주기
    private void returnQuota(Long postId, Long buyerId, Long endedClaimId) {
        if (purchaseQuotaRepository.decrease(postId, buyerId) != 1) {
            throw new IllegalStateException("당첨 " + endedClaimId + "의 구매 수를 돌려주지 못함");
        }
    }

    // 넘길 사람이 없으면 상품을 판매 중(ON_SALE)으로 되돌린다. 다음 정확한 댓글이 새로 당첨될 수 있다
    private void releaseProduct(Long lockedProductId, Long endedClaimId) {
        if (productRepository.release(lockedProductId, endedClaimId) != 1) {
            throw new IllegalStateException("상품 " + lockedProductId + "을 판매 중으로 되돌리지 못함");
        }
    }

    // 새 claim(WON, deadline_at = now + 5분)을 만들고 상품의 진행 중 당첨을 바꾼다. 상품은 RESERVED 그대로 (AC-13)
    private Claim handOver(Long lockedProductId, Long endedClaimId, OrderCandidate candidate, LocalDateTime now) {
        Product product = productRepository.getReferenceById(lockedProductId);
        Comment comment = commentRepository.getReferenceById(candidate.commentId());
        User buyer = userRepository.getReferenceById(candidate.userId());
        Claim next = claimRepository.save(Claim.won(product, comment, buyer, now));
        if (productRepository.handOver(lockedProductId, endedClaimId, next.getId()) != 1) {
            throw new IllegalStateException("상품 " + lockedProductId + "의 진행 중 당첨을 넘기지 못함");
        }
        return next;
    }
}
