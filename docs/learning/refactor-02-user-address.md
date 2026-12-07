# 학습 포인트 R-02. 내 정보와 배송지 (#50, D-44)

동작은 그대로고 리팩토링 전후 테스트가 모두 통과한다.

## 이 파트에서 익힐 것: 계층마다 맡은 일

| 계층 | 이 파트의 클래스 | 하는 일 |
|---|---|---|
| Controller | `MeController`, `AddressController` | URL과 입력을 받고 서비스에 넘긴다. `@AuthenticationPrincipal Long userId`로 로그인한 사람을 세션에서 꺼낸다 |
| DTO (request) | `AddressCreateRequest`, `SellerProfileRequest` | 요청 JSON의 모양과 검증 규칙(`@NotBlank`, `@Pattern`) |
| Service | `MeService`, `AddressService` | 규칙 확인(최대 10개, 기본 1개)과 트랜잭션 |
| Entity | `User`, `Address`, `SellerProfile` | DB 테이블 한 행. 값을 바꾸는 메서드(`change`, `changeAccount`)를 직접 가진다 |
| Repository | `UserRepository`, `AddressRepository` | DB 조회와 저장. 메서드 이름으로 쿼리를 만들거나 `@Query`로 직접 쓴다 |
| DTO (response) | `MeResponse`, `AddressResponse` | 응답 JSON의 모양. 비밀번호 해시 같은 값을 밖으로 내보내지 않는다 |

## 코드 읽는 순서

1. `AddressController`: URL 5개와 서비스 메서드 5개가 1:1. 경로에 userId가 없다는 점에 주목
2. `AddressService` 클래스 주석: 모든 변경 요청이 먼저 users 행을 잠그는 이유
3. `AddressService.addAddress`: 락 -> 개수 확인(`requireUnderLimit`) -> 기존 기본 내리기 -> 저장
4. `AddressRepository.changeDefault`: UPDATE 한 문장으로 기본을 바꾸는 방법과 그 함정(주석)
5. `MeService.getMe`: 회원, 기본 배송지, 판매자 계좌(`findSellerProfile`)를 모아 응답 하나로

## 무엇을 바꿨나 (커밋 순서)

| 커밋 | 바꾼 것 | 왜 |
|---|---|---|
| 1 | 컨트롤러, 서비스 4개 생성자를 `@RequiredArgsConstructor`로 | 파트 공통 기준 |
| 2 | 배송지 개수 확인을 `requireUnderLimit`로, 기본 처리와 락 이유 주석 | `addAddress`가 "무엇을 하는지" 순서대로 읽히게 |
| 3 | 판매자 계좌 조회를 `findSellerProfile`로 | `null`을 미리 만들고 if 안에서 덮어쓰는 모양은 따라가기 어렵다. "판매자가 아니면 null"을 메서드 첫 줄에서 바로 끝낸다 (early return) |

## 핵심 개념

- **비관적 락 `SELECT ... FOR UPDATE`:** `findByIdForUpdate`가 users 행을 잠그면 같은 사용자의 다른 배송지 요청은 커밋될 때까지 기다린다. 그래서 "기본 정확히 1개", "최대 10개"를 동시 요청에도 지킨다 (D-34)
- **왜 address가 아니라 users 행을 잠그나:** 새 배송지 추가는 아직 없는 행이라 잠글 수 없다. 사용자 한 명당 하나뿐인 users 행을 "줄 서는 자리"로 쓴다
- **벌크 UPDATE `@Modifying`:** `clearDefault`, `changeDefault`는 엔티티를 하나씩 읽지 않고 UPDATE 한 문장으로 바꾼다. `clearAutomatically = true`는 실행 뒤 영속성 컨텍스트를 비워 옛날 값이 남지 않게 한다
- **변경 감지(dirty checking):** `changeAddress`는 `save`를 부르지 않는다. 트랜잭션 안에서 읽은 엔티티의 값을 바꾸면 커밋할 때 JPA가 UPDATE를 보낸다
- **응답 DTO를 따로 두는 이유:** 엔티티를 그대로 내보내면 비밀번호 해시 같은 필드가 새고, 엔티티를 바꿀 때마다 API 모양이 같이 바뀐다
- **Early return:** 예외 경우를 메서드 앞에서 먼저 돌려보내면 남은 코드는 정상 경우만 다룬다

## 면접 질문 3개

1. 기본 배송지가 동시에 2개가 되는 걸 어떻게 막았나요? 왜 address가 아니라 users 행을 잠갔나요?
2. `changeAddress`에서 `save`를 호출하지 않는데 DB가 바뀌는 이유는? (변경 감지)
3. 엔티티를 그대로 응답으로 내보내지 않고 DTO로 바꾸는 이유는?

## 직접 해 볼 것

- `AddressRepository.changeDefault` 주석을 읽고, 대상이 남의 배송지일 때 무슨 일이 생기는지, 서비스의 어느 줄이 그걸 막는지 찾기
- `AddressConcurrencyTest`에서 "C-06 9개일 때 동시에 2개 추가" 테스트를 찾아, `lockUser` 줄을 지우면 왜 실패하는지 말해 보기 (실제로 지우고 돌려 봐도 좋다. 확인 뒤 되돌리기)
