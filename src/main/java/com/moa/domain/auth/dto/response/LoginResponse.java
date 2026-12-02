package com.moa.domain.auth.dto.response;

import com.moa.domain.user.entity.Role;
import com.moa.domain.user.entity.User;

public record LoginResponse(Long userId, Role role, String nickname) {

    public static LoginResponse from(User user) {
        return new LoginResponse(user.getId(), user.getRole(), user.getNickname());
    }
}
