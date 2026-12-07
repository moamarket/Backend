package com.moa.global.filter;

import com.moa.domain.user.entity.UserStatus;
import com.moa.domain.user.repository.UserRepository;
import com.moa.global.error.ErrorCode;
import com.moa.global.error.JsonErrorWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

// 로그인된 요청마다 DB의 status를 다시 본다. 세션에 예전 상태가 남아 있어도 정지 즉시 막힌다 (D-16)
@RequiredArgsConstructor
public class ActiveUserFilter extends OncePerRequestFilter {

    private final UserRepository userRepository;
    private final JsonErrorWriter jsonErrorWriter;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        Optional<Long> userId = loggedInUserId();
        if (userId.isPresent()) {
            Optional<UserStatus> status = userRepository.findStatusById(userId.get());
            if (status.isEmpty()) {
                // 세션은 있는데 회원 행이 없으면 비로그인으로 본다
                SecurityContextHolder.clearContext();
            } else if (status.get() == UserStatus.SUSPENDED) {
                // 다음 필터와 컨트롤러로 넘기지 않고 여기서 403으로 끝낸다
                jsonErrorWriter.write(response, ErrorCode.ACCOUNT_SUSPENDED);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    // 세션에서 꺼낸 로그인 정보. 로그인할 때 principal에 회원 id(Long)를 넣었다 (SessionLoginHandler)
    private Optional<Long> loggedInUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Long userId) {
            return Optional.of(userId);
        }
        return Optional.empty();
    }
}
