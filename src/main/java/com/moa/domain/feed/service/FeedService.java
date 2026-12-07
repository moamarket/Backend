package com.moa.domain.feed.service;

import com.moa.domain.claim.dto.ActiveClaimView;
import com.moa.domain.claim.entity.ClaimStatus;
import com.moa.domain.claim.repository.ClaimRepository;
import com.moa.domain.comment.dto.CommentView;
import com.moa.domain.comment.repository.CommentRepository;
import com.moa.domain.feed.dto.response.FeedClaimResponse;
import com.moa.domain.feed.dto.response.FeedProductResponse;
import com.moa.domain.feed.dto.response.FeedResponse;
import com.moa.domain.feed.dto.response.MyClaimResponse;
import com.moa.domain.post.entity.Product;
import com.moa.domain.post.entity.SalePost;
import com.moa.domain.post.repository.ProductRepository;
import com.moa.domain.post.repository.SalePostRepository;
import com.moa.global.error.ApiException;
import com.moa.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 읽기만 한다. 만료, 승계 같은 쓰기는 일으키지 않는다 (04 문서 3장). 폴링이 몰려도 락을 만들지 않는다
@Service
@RequiredArgsConstructor
public class FeedService {

    public static final int COMMENT_PAGE_SIZE = 100;
    // afterId보다 작은 id라도 이 시간 안에 만든 댓글은 다시 준다. 댓글 INSERT에서 커밋까지 걸리는 시간보다 넉넉하게
    public static final Duration RECENT_OVERLAP = Duration.ofSeconds(5);

    private final Clock clock;
    private final SalePostRepository salePostRepository;
    private final ProductRepository productRepository;
    private final ClaimRepository claimRepository;
    private final CommentRepository commentRepository;

    // 비로그인이면 viewerId가 null. 한 트랜잭션 안의 조회는 같은 스냅샷을 봐서 상품 상태와 댓글이 서로 어긋나지 않는다.
    // 응답 = 서버 시각 + 글 상태 + 상품별 진행 중 당첨 + 새 댓글 + 내 당첨
    @Transactional(readOnly = true)
    public FeedResponse getFeed(Long postId, Long viewerId, long afterId) {
        SalePost post = findViewablePost(postId, viewerId);
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
        boolean viewerIsSeller = post.isWrittenBy(viewerId);

        List<FeedProductResponse> products = findProducts(postId, viewerIsSeller);

        // 하나 더 읽어서 다음 쪽이 있는지 안다
        List<CommentView> comments = commentRepository.findFeedComments(postId, afterId,
                now.minus(RECENT_OVERLAP), PageRequest.of(0, COMMENT_PAGE_SIZE + 1));
        boolean hasMore = comments.size() > COMMENT_PAGE_SIZE;
        if (hasMore) {
            comments = comments.subList(0, COMMENT_PAGE_SIZE);
        }

        List<MyClaimResponse> myClaims = findMyClaims(postId, viewerId);
        return new FeedResponse(now, post.getStatus(), products, comments, hasMore, myClaims);
    }

    // DRAFT 글은 작성자만 본다. 남에게는 없는 글과 같은 404
    private SalePost findViewablePost(Long postId, Long viewerId) {
        SalePost post = salePostRepository.findById(postId)
                .orElseThrow(() -> new ApiException(ErrorCode.POST_NOT_FOUND));
        if (post.isDraft() && !post.isWrittenBy(viewerId)) {
            throw new ApiException(ErrorCode.POST_NOT_FOUND);
        }
        return post;
    }

    // 당첨 표시는 product.current_claim_id로 그린다. 예전 댓글의 당첨이 바뀌어도 afterId 폴링에 반영된다 (AC-17)
    private List<FeedProductResponse> findProducts(Long postId, boolean viewerIsSeller) {
        List<Product> products = productRepository.findByPostIdOrderByIdAsc(postId);
        Map<Long, ActiveClaimView> claimsById = findActiveClaims(products);
        return products.stream()
                .map(product -> toFeedProduct(product, claimsById, viewerIsSeller))
                .toList();
    }

    // 상품마다 따로 묻지 않고, 진행 중 당첨 id를 모아 한 번에 읽는다 (N+1 쿼리 방지)
    private Map<Long, ActiveClaimView> findActiveClaims(List<Product> products) {
        List<Long> claimIds = products.stream()
                .map(Product::getCurrentClaimId)
                .filter(Objects::nonNull)
                .toList();
        if (claimIds.isEmpty()) {
            return Map.of();
        }
        return claimRepository.findActiveViews(claimIds).stream()
                .collect(Collectors.toMap(ActiveClaimView::claimId, Function.identity()));
    }

    // 진행 중 당첨이 없으면 claim은 null. 실명은 판매자에게만 보인다
    private FeedProductResponse toFeedProduct(Product product, Map<Long, ActiveClaimView> claimsById,
            boolean viewerIsSeller) {
        FeedClaimResponse claim = null;
        if (product.getCurrentClaimId() != null) {
            ActiveClaimView view = claimsById.get(product.getCurrentClaimId());
            if (view != null) {
                claim = FeedClaimResponse.of(view, viewerIsSeller);
            }
        }
        return new FeedProductResponse(product.getId(), product.getItemNo(), product.getStatus(), claim);
    }

    // 비로그인은 당첨이 없다. 로그인했으면 이 글에서 내 진행 중 당첨(입금 계좌, 금액 포함)
    private List<MyClaimResponse> findMyClaims(Long postId, Long viewerId) {
        if (viewerId == null) {
            return List.of();
        }
        return claimRepository.findMyClaims(postId, viewerId, ClaimStatus.IN_PROGRESS).stream()
                .map(MyClaimResponse::from)
                .toList();
    }
}
