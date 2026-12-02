package com.moa.domain.post.dto.response;

import com.moa.domain.post.entity.PostStatus;
import java.time.LocalDateTime;

// 판매 오픈과 종료의 응답
public record PostStatusResponse(PostStatus status, LocalDateTime openedAt) {
}
