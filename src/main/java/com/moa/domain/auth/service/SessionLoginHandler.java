package com.moa.domain.auth.service;

import com.moa.domain.user.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

// 인증이 끝난 회원을 서버 세션에 로그인 상태로 저장한다 (D-16)
@Component
@RequiredArgsConstructor
public class SessionLoginHandler {

    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;

    // 1. 세션 id 바꾸기 -> 2. 세션에 로그인 정보 저장 -> 3. 로그인 전 CSRF 토큰 버리기
    public void login(User user, HttpServletRequest request, HttpServletResponse response) {
        changeSessionIdIfExists(request);
        saveAuthentication(user, request, response);
        discardCsrfToken(request, response);
    }

    // 세션 고정 공격 방지. 로그인 전 세션이 있으면 id를 새로 바꿔, 공격자가 미리 심어 둔 예전 id를 못 쓰게 한다
    private void changeSessionIdIfExists(HttpServletRequest request) {
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
    }

    // 세션에는 회원 id와 역할만 둔다. 정지 여부는 요청마다 DB에서 본다 (ActiveUserFilter).
    // 컨트롤러의 @AuthenticationPrincipal Long userId가 여기서 넣은 user.getId()다
    private void saveAuthentication(User user, HttpServletRequest request, HttpServletResponse response) {
        GrantedAuthority role = new SimpleGrantedAuthority("ROLE_" + user.getRole().name());
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(role));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

    // 로그인 전에 새어 나간 CSRF 토큰을 로그인 뒤에 못 쓰게 버린다. 다음 요청에서 새 토큰이 발급된다
    private void discardCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        csrfTokenRepository.saveToken(null, request, response);
    }
}
