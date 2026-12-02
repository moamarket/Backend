package com.moa.domain.deposit.dto.response;

import com.moa.domain.claim.entity.ClaimStatus;
import java.time.LocalDateTime;

public record ConfirmResponse(Long claimId, ClaimStatus status, LocalDateTime confirmedAt) {
}
