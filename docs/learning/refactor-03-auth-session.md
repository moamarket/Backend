# 학습 포인트 R-03. 회원가입, 로그인, 세션 (#51, D-44)

동작은 그대로다. 테스트 하나(`A-05`)만 고쳤다: 가입 시각을 앱 `Clock`으로 읽게 바꿔서, "실제 현재 시각 이후인가" 대신 "테스트 고정 시계 값과 같은가"로 확인한다. 확인하려는 뜻(본문의 시각을 무시하고 서버 시각을 쓴다)은 같다.

## 이 파트에서 익힐 것: 컨트롤러 앞에 있는 필터

파트 1의 흐름도에서 "Security 필터"로 뭉뚱그린 부분이다.

```
요청
 -> 세션에서 로그인 정보 꺼내기 (SecurityContext)
 -> CSRF 확인 (POST, PUT, DELETE만)
 -> ActiveUserFilter: 정지 회원이면 여기서 403으로 끝
 -> URL 규칙: 로그인 필요한데 안 했으면 401, 역할이 안 맞으면 403
 -> 컨트롤러 (@AuthenticationPrincipal Long userId)
```

필터에서 막힌 요청은 컨트롤러에 오지 않는다. 그래서 `GlobalExceptionHandler`가 아니라 `JsonErrorWriter`가 에러 JSON을 직접 쓴다.

## 코드 읽는 순서

1. `SecurityConfig` 클래스 주석과 `authorizeHttpRequests`: 어떤 URL을 누가 부를 수 있나
2. `AuthController.login`: `authService.authenticate`(아이디, 비밀번호 확인) -> `sessionLoginHandler.login`(세션에 저장)
3. `SessionLoginHandler.login`: 세 줄이 세 단계. 각 private 메서드 주석이 "왜"를 말한다
4. `ActiveUserFilter`: 로그인된 요청마다 DB에서 정지 여부를 다시 본다
5. `AuthService.signupBuyer`, `signupSeller`: 가입과 기본 배송지가 한 트랜잭션. 중복 아이디는 DB 유니크로 막는다 (`saveUser` 주석)

## 무엇을 바꿨나 (커밋 순서)

| 커밋 | 바꾼 것 | 왜 |
|---|---|---|
| 1 | 컨트롤러, 서비스, 필터, `JsonErrorWriter` 생성자를 Lombok으로 | 파트 공통 기준 |
| 2 | 가입 시각을 `LocalDateTime.now()` 대신 `LocalDateTime.now(clock)` | 프로젝트의 다른 시각은 모두 `Clock` 빈으로 읽는다. 시각을 읽는 방법이 하나여야 테스트에서 시간을 고정할 수 있다 |
| 3 | `SessionLoginHandler.login`을 세 메서드로 | 주석 세 개로 나뉘던 단계를 메서드 이름으로. 이제 `login` 세 줄만 읽어도 순서가 보인다 |
| 4 | `ActiveUserFilter`에서 로그인 회원 id 꺼내기를 `loggedInUserId`로 | `instanceof` 패턴 매칭과 상태 분기가 한 if에 섞여 있었다 |
| 5 | `SecurityConfig`에 필터 순서와 URL 규칙 순서 주석 | 설정 코드만 보면 요청이 어떤 순서로 지나가는지 알 수 없다 |

## 핵심 개념

- **세션 로그인:** 로그인하면 서버가 세션(서버 메모리의 저장 공간)에 회원 id와 역할을 넣고, 브라우저는 세션 id만 쿠키(`JSESSIONID`)로 들고 다닌다. JWT와 달리 서버가 상태를 갖는다 (D-16, ADR-004)
- **세션 고정(session fixation) 공격:** 공격자가 미리 아는 세션 id를 피해자가 쓰게 만든 뒤, 피해자가 로그인하면 그 id로 들어오는 공격. 로그인할 때 세션 id를 바꿔서 막는다
- **CSRF:** 다른 사이트가 사용자 브라우저의 쿠키를 이용해 몰래 요청을 보내는 공격. 쿠키로는 알 수 없는 토큰을 헤더(`X-XSRF-TOKEN`)로 같이 보내게 해서 막는다. 로그인 직후 토큰을 새로 발급하는 것도 같은 이유
- **요청마다 정지 여부 확인:** 세션에 "ACTIVE"를 넣어 두면 정지해도 세션이 끝날 때까지 쓸 수 있다. 상태 컬럼 하나만 읽는 쿼리라 비용이 작다
- **로그인 실패 메시지 통일:** 없는 아이디와 틀린 비밀번호에 같은 응답을 주면, 공격자가 어떤 아이디가 가입돼 있는지 알아낼 수 없다
- **DB 유니크 제약을 최종 방어선으로:** "먼저 조회해서 없으면 저장"은 동시에 두 요청이 오면 둘 다 통과한다. 유니크 제약 위반 예외를 409로 바꾼다
- **`Clock` 주입:** 코드가 `LocalDateTime.now()`를 직접 부르면 테스트가 시간을 정할 수 없다. 시계를 빈으로 주입하면 테스트에서 고정 시계로 바꿔 끼운다

## 면접 질문 3개

1. 세션 방식과 JWT 방식의 차이, 그리고 이 프로젝트가 세션을 고른 이유는? (즉시 로그아웃과 정지, 서버 한 대)
2. 로그인할 때 세션 id를 바꾸는 이유는? (세션 고정 공격)
3. 회원가입 아이디 중복을 "조회 후 저장"이 아니라 DB 유니크 제약으로 막은 이유는? (조회와 저장 사이의 경쟁)

## 직접 해 볼 것

- `SessionCookieTest`를 열어 `L-02` 테스트가 로그인 전후 세션 id 변경을 어떻게 확인하는지 읽기
- `SecurityConfig`의 `/api/posts/*/comments` 규칙을 `/api/posts/**` 규칙 아래로 옮기면 구매자가 댓글을 못 다는 이유를 말해 보기
- `SignupConcurrencyTest`가 같은 아이디 동시 가입에서 무엇을 확인하는지 읽기
