# 05. 배포: Vercel + EC2 docker compose

> 2026-12-13, 작성: Claude, 상태: **결정됨 (D-46, A)**
> 입력: 정수 결정 "A로 가자"(프론트 Vercel, 스프링과 MySQL은 EC2 docker compose, `/api`는 Vercel rewrites), ADR-004(세션 쿠키), ADR-008(2초 폴링), ADR-009(이미지 로컬 디스크), ADR-010(같은 도메인), D-36(배포 전 Flyway), Infra CLAUDE.md(서버 1대 전제)
> 참고한 정수 경험: MyFave(Vercel + EC2 docker compose, API는 서브도메인, JWT 헤더라 도메인이 달라도 됨, Actions 없음), rising-sun(한 도메인에서 `/api`만 백엔드로)

## 1. 핵심 개념
- **리버스 프록시:** 브라우저는 프록시 하나에만 요청하고, 프록시가 경로를 보고 뒤의 서버로 넘긴다. 브라우저 입장에서는 화면과 API가 같은 출처(origin)다.
- **Vercel 외부 rewrites:** `vercel.json`의 `rewrites`에 바깥 주소를 적으면 Vercel이 리버스 프록시가 된다. 주소창은 그대로고 응답만 바깥 서버에서 온다. 리다이렉트와 달리 브라우저는 EC2 주소를 모른다.
- **docker compose:** 컨테이너 여러 개(스프링, MySQL)를 파일 하나로 띄우고 같은 네트워크에 묶는다. 서버 1대용 도구라 MoA 전제(ADR-004, 006, 007)와 맞는다.
- **CI:** PR마다 빌드와 테스트를 자동으로 돌려 깨진 코드가 develop에 들어가지 않게 한다.

> 면접 질문 예시: "리버스 프록시와 리다이렉트의 차이는 무엇이고, 세션 쿠키 인증에서 왜 리버스 프록시를 고르나요?"

## 2. 왜 같은 도메인인가 (서브도메인 분리를 버린 이유)
- MoA는 JWT 헤더가 아니라 **세션 쿠키**다(ADR-004). `api.moa.xx`로 나누면 쿠키 `Domain`, `SameSite`, CORS `credentials`를 같이 맞춰야 한다.
- 사파리와 인스타 인앱 브라우저는 서드파티 쿠키를 막는다. 도메인이 아예 다르면(`*.vercel.app`과 EC2) 로그인이 안 된다.
- `/api`를 같은 도메인 경로로 두면 쿠키가 퍼스트파티라 CORS 설정 자체가 없다. 개발 때 Vite 프록시와 구조가 같다(ADR-010).

## 3. 구조
```
브라우저 ──https──> Vercel (moa 도메인)
                     ├─ /            정적 파일 (React 빌드)
                     ├─ /api/*   ──> EC2:8080 /api/*     (rewrites)
                     └─ /images/* ─> EC2:8080 /images/*  (rewrites, 업로드 사진)
EC2 (서버 1대, docker compose)
  ├─ app   : 스프링 부트 (8080만 밖으로)
  ├─ mysql : MySQL 8.4 (밖으로 안 염, 볼륨 mysql-data)
  └─ 볼륨 uploads : 이미지 파일 (ADR-009)
```
- SPA 새로고침 404 방지: rewrites 마지막에 `/(.*)` → `/index.html`.
- `/images/*`도 넘겨야 한다. 사진 URL이 `/images/{imageKey}`라서(03 문서) 빠뜨리면 사진만 깨진다.

## 4. A와 B 비교 (결정 때 본 것)
| | A. Vercel rewrites (결정) | B. EC2 + Nginx |
|---|---|---|
| 프록시 | Vercel | Nginx 직접 설정 |
| HTTPS | Vercel이 자동 | Let's Encrypt 직접 |
| 프론트 배포 | main 머지하면 Vercel이 자동 | 빌드 파일을 EC2로 옮기는 단계 필요 |
| 지연 | 폴링마다 Vercel을 한 번 더 거침 | 한 번에 도착 |
| 비용 | Vercel Hobby 무료 + EC2 | EC2만 |
| 배우는 것 | 정수가 MyFave에서 해 본 구조 | 리버스 프록시 설정을 직접 |

## 5. 확인된 것과 첫 배포 때 확인할 것
문서로 확인한 것:
- 외부 rewrites 프록시 타임아웃은 **120초**(모든 요금제). 넘으면 `ROUTER_EXTERNAL_TARGET_ERROR` ([limits](https://vercel.com/docs/limits)).
- Vercel은 `x-forwarded-for`, `x-forwarded-proto`, `x-forwarded-host`를 붙여서 넘긴다 ([rewrites](https://vercel.com/docs/rewrites)).
- 2026-04-06 이후 만든 프로젝트는 바깥 서버의 `Cache-Control`을 따라 캐시한다. **API 응답이 공유 캐시에 남으면 남의 응답(로그인 정보)이 보일 수 있으므로** 스프링이 `/api` 응답에 `Cache-Control: no-store`를 보내야 한다 (Spring Security 기본값이 이미 `no-cache, no-store`).
- 우회 차단: rewrite에 비밀 헤더를 붙이고 스프링이 그 헤더 없는 요청을 거절하는 방식을 문서가 권한다.

문서에서 못 찾은 것 (첫 배포 때 직접 확인):
- **요청 본문 크기 상한.** Vercel 함수는 4.5MB가 기본인데, 외부 rewrites에도 같은 상한이 있는지 문서에 없다. 사진은 1장 10MB까지라(03 문서 Q-3) 걸릴 수 있다. 첫 배포 때 5MB 넘는 사진으로 확인하고, 막히면 화면에서 사진을 줄여 올리는 방법을 옵션으로 묻는다.
- `Set-Cookie`, `Cookie` 헤더가 그대로 오가는지. 로그인 한 번으로 바로 확인된다.
- 목적지가 `http://`나 IP 주소여도 되는지. 예시는 모두 https 도메인이다.

## 6. EC2 크기
- 스프링(JVM)과 MySQL을 한 대에 올리면 메모리 1GB(t3.micro)는 빠듯하다. JVM 힙을 `-Xmx512m`으로 묶고 스왑 2GB를 켜면 학습용 트래픽은 버틴다.
- 여유를 원하면 t3.small(2GB). 비용과 크레딧은 정수 계정 상황에 따라 다르다.

## 7. 배포 전에 먼저 할 일 (이미 정한 것)
- **Flyway (D-36):** 지금 `ddl-auto: update`라 운영 DB에서 컬럼 이름 변경, 삭제를 못 한다. 운영 프로필은 `ddl-auto: validate` + Flyway.
- **도서산간 우편번호 목록 (STATUS 43줄):** 지금은 제주, 울릉만 있다.
- 세션 쿠키 `Secure`: 브라우저와 Vercel 사이는 https라 운영 프로필에서 켠다.

## 8. 정수가 직접 할 일
- Vercel: GitHub 로그인, moamarket/Frontend 가져오기 (Production 브랜치 main)
- AWS: EC2 만들기(Ubuntu, 보안 그룹 22는 내 IP만, 8080), 탄력적 IP, SSH 키
- 도메인: 살지, 처음엔 `*.vercel.app`으로 갈지
- 시크릿: DB 비밀번호, rewrite 비밀 헤더 값을 EC2의 `.env`에만 둔다(레포에 안 올림)
