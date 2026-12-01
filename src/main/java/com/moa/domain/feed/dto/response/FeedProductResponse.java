package com.moa.domain.feed.dto.response;

import com.moa.domain.post.entity.ProductStatus;

// 진행 중 당첨이 없으면 claim은 null
public record FeedProductResponse(Long productId, String itemNo, ProductStatus status, FeedClaimResponse claim) {
}
