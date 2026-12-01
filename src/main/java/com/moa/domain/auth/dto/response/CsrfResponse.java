package com.moa.domain.auth.dto.response;

public record CsrfResponse(String headerName, String token) {
}
