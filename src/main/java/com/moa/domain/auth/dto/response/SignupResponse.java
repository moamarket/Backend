package com.moa.domain.auth.dto.response;

import com.moa.domain.user.entity.Role;
import com.moa.domain.user.entity.User;

public record SignupResponse(Long userId, Role role) {

    public static SignupResponse from(User user) {
        return new SignupResponse(user.getId(), user.getRole());
    }
}
