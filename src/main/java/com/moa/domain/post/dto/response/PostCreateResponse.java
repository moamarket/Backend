package com.moa.domain.post.dto.response;

import com.moa.domain.post.entity.PostStatus;

public record PostCreateResponse(Long postId, PostStatus status) {
}
