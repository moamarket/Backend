# 학습 포인트 R-04. 판매 글과 상품 (#52, D-44)

동작은 그대로고 리팩토링 전후 테스트가 모두 통과한다.

## 이 파트에서 익힐 것: 상태가 바뀌는 데이터 다루기

판매 글은 `DRAFT -> OPEN -> CLOSED` 한 방향으로만 바뀐다. 이 파트에서 처음으로 "조건부 UPDATE"가 나온다. 파트 5~7의 선착순, 만료, 입금도 모두 같은 방식이라 여기서 확실히 익혀 두면 뒤가 쉬워진다.

## 코드 읽는 순서

1. `PostStatus`, `ProductStatus`: 글과 상품이 가질 수 있는 상태
2. `PostController`: 이미지 키 확인(`imageService.requireUploaded`)을 서비스 호출 **전에** 하는 점
3. `PostService.createPost`: 글, 사진, 상품을 한 트랜잭션으로 저장
4. `PostService.updatePost`: 잠금(`findMyPostForUpdate`) -> 상품 교체(`replaceProducts`) -> 제목, 본문 -> 사진 교체(`replaceImages`)
5. `PostService.openPost`, `closePost` + `SalePostRepository.open`, `close`: 조건부 UPDATE와 "0행이면 이유 읽기"
6. `ProductRepository`의 `reserve`, `markSold`, `release`, `handOver`: 파트 5~7에서 쓰는 상품 상태 전이. 지금은 WHERE 조건만 눈으로 익혀 둔다

## 무엇을 바꿨나 (커밋 순서)

| 커밋 | 바꾼 것 | 왜 |
|---|---|---|
| 1 | 컨트롤러, 서비스 생성자를 Lombok으로 | 파트 공통 기준 |
| 2 | 글 작성, 오픈 시각을 `Clock`으로, `now()` 메서드로 모음 | 시각을 읽는 방법을 하나로. 마이크로초 자르기도 한곳에서 |
| 3 | `updatePost`의 상품 교체와 사진 교체를 `replaceProducts`, `replaceImages`로, 이미지 응답 만들기를 `toImageResponse`로, 유니크 위반 구분을 `isItemNoDuplicate`로 | if 안에 if가 있던 `updatePost`가 네 줄짜리 순서도가 됐다. private 메서드는 public 메서드 아래로 모았다 |

## 핵심 개념

- **조건부 UPDATE:** `UPDATE sale_post SET status='OPEN' WHERE id=? AND status='DRAFT' AND 상품이 있음`. 조건을 WHERE에 넣으면 "확인"과 "변경"이 한 문장이라 그 사이에 다른 요청이 끼어들 틈이 없다. 결과는 바뀐 행 수(1 또는 0)로 받는다
- **0행이면 이유를 따로 읽는다:** `openPost`는 0행을 받으면 글을 읽어서 이미 OPEN(200, 멱등), DRAFT인데 상품 없음(400), CLOSED(409)를 구분한다
- **멱등(idempotent):** 같은 요청을 여러 번 보내도 결과가 같다. 판매 오픈 버튼을 두 번 눌러도 `opened_at`은 처음 값 그대로
- **한 트랜잭션으로 묶기:** 글, 사진, 상품 중 하나라도 실패하면 모두 되돌린다. 상품 없는 반쪽 글이 남지 않는다
- **외부 호출은 트랜잭션 밖에:** 이미지 존재 확인은 S3로 바뀌면 네트워크 호출이다. 트랜잭션 안에서 기다리면 DB 연결과 락을 오래 잡는다. 그래서 컨트롤러에서 먼저 한다
- **`SELECT ... FOR UPDATE`로 수정과 오픈 줄 세우기:** 수정 중에 오픈이 끼어들면 "OPEN인데 상품이 바뀐" 글이 생길 수 있다. 수정은 글 행을 잠그고 시작한다
- **벌크 DELETE와 유니크:** 상품을 엔티티 remove로 지우면 JPA가 INSERT 뒤에 DELETE를 보내서 같은 번호를 다시 넣을 때 유니크에 걸린다. 그래서 `deleteByPostId`로 바로 지운다 (`ProductRepository` 주석)

## 면접 질문 3개

1. "상태 확인 후 변경"을 조건부 UPDATE 한 문장으로 한 이유는? 바뀐 행이 0이면 어떻게 처리했나요?
2. 판매 오픈 API를 멱등하게 만든 방법은? (조건부 UPDATE, 이미 OPEN이면 처음 opened_at 그대로 200)
3. 이미지 존재 확인을 서비스의 트랜잭션 안이 아니라 컨트롤러에서 먼저 한 이유는? (외부 호출이 DB 연결과 락을 오래 잡지 않게)

## 직접 해 볼 것

- `SalePostRepository.open`의 WHERE 조건 세 개를 하나씩 빼면 각각 어떤 버그가 생기는지 말해 보기
- `PostIntegrationTest`에서 오픈을 두 번 보내는 테스트를 찾아, 두 번째 응답의 `openedAt`이 왜 첫 번째와 같은지 코드로 설명하기
- `SalePost`에 상태를 바꾸는 메서드가 일부러 없는 이유를 클래스 주석에서 찾기
