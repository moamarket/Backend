# ADR-011. 배포: 프론트 Vercel, 백엔드 EC2 docker compose, `/api`는 Vercel rewrites

- 결정: 2026-12-13 (D-46), 결정자: 정수, 상태: 확정
- 관련: [05 리서치](../research/05-deploy.md), ADR-004(세션 쿠키), ADR-008(폴링), ADR-009(이미지 로컬 디스크), ADR-010(같은 도메인), D-36(Flyway)

## 결정
- 프론트(React 빌드 결과)는 **Vercel**에 둔다. moamarket/Frontend의 main에 머지되면 Vercel이 자동 배포한다.
- 스프링과 MySQL은 **EC2 한 대에서 docker compose**로 띄운다. 배포용 compose와 `.env` 예시는 Infra 레포, 스프링 이미지 `Dockerfile`은 Backend 레포에 둔다.
- 브라우저는 Vercel 도메인 하나만 본다. `vercel.json` rewrites로 `/api/*`와 `/images/*`를 EC2로 넘긴다.
- **CI는 GitHub Actions**로 PR마다 돌린다. Backend는 `./gradlew build`(Testcontainers 테스트 포함), Frontend는 `npm run lint`와 `npm run build`.
- EC2 배포는 처음엔 SSH로 접속해 `git pull`과 `docker compose up -d --build`를 직접 한다. 자동 배포(CD)는 넣지 않는다.

## 이유
- 세션 쿠키라 화면과 API가 같은 출처여야 쿠키가 퍼스트파티가 된다. 그래야 CORS 설정이 없고, 사파리와 인앱 브라우저의 서드파티 쿠키 차단에 안 걸린다.
- HTTPS, 정적 파일 배포, 프록시를 Vercel이 한 번에 해 줘서 서버에서 설정할 것이 가장 적다.
- 서버 1대 전제(ADR-004, 006, 007)라 compose로 충분하다.
- 정수가 MyFave에서 Vercel + EC2 compose를 해 봐서 새로 배울 것이 rewrites 하나뿐이다.

## 버린 대안
- **B. EC2 + Nginx (정적 파일 서빙과 `/api` 프록시를 직접):** 폴링이 한 번에 도착하고 리버스 프록시를 직접 배운다. 하지만 HTTPS 인증서와 프론트 빌드 배포를 직접 해야 한다.
- **서브도메인 분리 (MyFave 방식, `api.도메인`):** JWT 헤더라면 괜찮지만 세션 쿠키에서는 `Domain`, `SameSite`, CORS `credentials`를 같이 맞춰야 한다. 도메인을 사기 전(`*.vercel.app`)에는 쿠키가 서드파티라 로그인이 안 된다.
- **쿠버네티스, Terraform:** 서버 1대에 과하다.
- **처음부터 CD(Actions가 EC2에 자동 배포):** SSH 키를 GitHub 시크릿에 넣어야 하고 실패 지점이 늘어난다. 배포가 잦아지면 다시 본다.

## 장애 시나리오 / 리스크
- **EC2가 죽으면** 화면은 Vercel에서 뜨지만 `/api`가 전부 실패한다. 서버 1대라 받아들인다. compose의 `restart: unless-stopped`로 프로세스 재시작만 막는다.
- **Vercel이 API 응답을 캐시하면** 다른 사람의 응답이 보일 수 있다. 스프링이 `/api` 응답에 `Cache-Control: no-store`를 보내는지 첫 배포 때 확인한다 (Spring Security 기본값).
- **사진 업로드가 Vercel 본문 상한에 걸릴 수 있다.** 외부 rewrites의 상한이 문서에 없다. 첫 배포 때 5MB 넘는 사진으로 확인한다.
- **누군가 EC2 주소로 바로 요청하면** Vercel을 우회한다. rewrite에 비밀 헤더를 붙이고 스프링이 그 헤더가 없는 요청을 거절한다. 보안 그룹으로 22번은 정수 IP만 연다.
- **Vercel과 EC2 사이가 http면** 그 구간에서 세션 쿠키가 평문으로 간다. 도메인을 사면 EC2에도 HTTPS를 붙인다.
- **메모리 부족:** t3.micro(1GB)에 JVM과 MySQL을 같이 올리면 OOM이 날 수 있다. JVM 힙 상한과 스왑으로 막고, 모자라면 t3.small로 올린다.
- **이미지 파일 유실:** 이미지는 compose 볼륨에 있어서 EC2를 새로 만들면 사라진다 (ADR-009 리스크 그대로, S3로 옮길 때 해결).

## 다시 볼 조건
- 폴링 지연이 체감되거나 Vercel 사용량 한도에 닿으면 B(Nginx)로 옮긴다. 프론트 코드는 그대로다(같은 `/api` 경로).
- 서버를 2대 이상으로 늘리면 세션 저장소, 스케줄러, 락(ADR-004, 006, 007)부터 다시 본다.

## 면접 질문 예시
"프론트와 API를 다른 도메인에 두면 세션 쿠키 인증에 어떤 문제가 생기고, 어떻게 피했나요?"
