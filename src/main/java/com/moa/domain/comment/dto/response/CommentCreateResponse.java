package com.moa.domain.comment.dto.response;

import com.moa.domain.claim.entity.Claim;
import com.moa.domain.claim.entity.ClaimStatus;
import com.moa.domain.comment.entity.Comment;
import com.moa.domain.comment.entity.CommentType;
import java.time.LocalDateTime;

// 당첨이 아니면 won=false, claim=null
public record CommentCreateResponse(Long commentId, CommentType type, Long productId, boolean won,
        ClaimSummary claim) {

    public record ClaimSummary(Long claimId, ClaimStatus status, LocalDateTime deadlineAt) {
    }

    public static CommentCreateResponse of(Comment comment, Long productId, Claim claim) {
        if (claim == null) {
            return new CommentCreateResponse(comment.getId(), comment.getType(), productId, false, null);
        }
        return new CommentCreateResponse(comment.getId(), comment.getType(), productId, true,
                new ClaimSummary(claim.getId(), claim.getStatus(), claim.getDeadlineAt()));
    }
}
