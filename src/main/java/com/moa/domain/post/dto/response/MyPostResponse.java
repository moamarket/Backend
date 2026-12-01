package com.moa.domain.post.dto.response;

import com.moa.domain.post.entity.PostStatus;
import java.time.LocalDateTime;

public record MyPostResponse(Long postId, String title, PostStatus status, LocalDateTime openedAt,
        long productCount) {
}
