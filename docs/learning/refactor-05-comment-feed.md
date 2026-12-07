# 학습 포인트 R-05. 댓글 주문과 피드 (#53, D-44)

동작은 그대로고 리팩토링 전후 테스트가 모두 통과한다.

## 이 파트에서 익힐 것: 서비스의 핵심 기능 "댓글 선착순"

구매자가 `1 빈티지원피스`라고 댓글을 달면, 그 상품의 첫 정확한 댓글이 당첨된다. 이 파트는 그 판정(`CommentService`)과, 화면이 2초마다 새 댓글과 당첨 표시를 받아 가는 피드(`FeedService`)다.

```
댓글 작성
 -> 글 확인 (DRAFT 404, CLOSED 409)
 -> OrderMatcher: 내용이 "번호 + 상품명"과 정확히 맞나? (판매자 본인 댓글은 제외)
    아니면 -> 일반 댓글 저장
    맞으면 -> 상품 잠금 -> 시각 -> 구매 한도 한 칸 얻기 -> 주문 댓글 저장 -> 한 칸 얻었으면 당첨(claim)
```

## 코드 읽는 순서

1. `OrderMatcher`: 순수 함수라 DB 없이 읽힌다. `OrderMatcherTest`를 같이 보면 어떤 댓글이 주문인지 바로 보인다
2. `CommentService.createComment`: 위 흐름도와 같은 순서의 다섯 줄
3. `CommentService.saveOrderComment`: 줄마다 주석이 "왜 이 순서인가"를 말한다. 이 파트에서 가장 중요한 메서드
4. `FeedController` 주석 -> `FeedService.getFeed`: 응답 하나를 이루는 다섯 조각
5. `CommentRepository.findFeedComments` 주석: "마지막 id 이후"만으로는 댓글을 놓치는 이유

## 무엇을 바꿨나 (커밋 순서)

| 커밋 | 바꾼 것 | 왜 |
|---|---|---|
| 1 | 컨트롤러, 서비스 4개 생성자를 Lombok으로 | 파트 공통 기준 |
| 2 | `createComment`를 `findCommentablePost`, `saveNormalComment`, `saveOrderComment`로 | 40줄 메서드에 글 확인, 일반 댓글, 주문 댓글이 이어져 있었다. 이제 `createComment`는 갈림길만 보여 주고, 선착순 판정은 `saveOrderComment` 하나에 모였다 |
| 3 | 피드의 `findViewablePost`, `findActiveClaims`, `toFeedProduct`, `findMyClaims` 분리 | 삼항 연산자 안에 삼항 연산자가 있던 람다를 if 두 개짜리 메서드로. 읽을 때 머릿속에 들고 있을 조건이 줄었다 |

## 핵심 개념

- **락을 잡는 순서와 데드락:** 댓글 INSERT는 상품 FK를 검사하며 상품 행에 공유 락을 잡는다. 여러 요청이 공유 락을 쥔 채 배타 락을 기다리면 서로 막힌다. 그래서 상품 행을 먼저 `FOR UPDATE`로 잡고 나서 INSERT한다
- **락 뒤에 시각 읽기:** 락을 기다린 시간만큼 입금 5분이 줄면 안 된다. 그래서 `now()`는 락을 잡은 다음 줄에 있다
- **구매 한도(quota)도 조건부 UPDATE:** "이 글에서 이 사람의 진행 중 당첨 < 5"를 WHERE에 넣고 바뀐 행 수로 판단한다 (파트 6에서 자세히)
- **짧은 폴링:** 웹소켓 대신 2초마다 GET. 서버가 상태를 들고 있지 않아 단순하지만 요청이 많다 (D-18, ADR-008)
- **afterId만으로는 놓치는 댓글:** id는 INSERT 때 정해지고 남에게 보이는 건 COMMIT 때다. id 10이 id 11보다 늦게 커밋되면, 11을 받은 화면은 다음에 `afterId=11`로 물어서 10을 영원히 못 받는다. 그래서 최근 5초 댓글을 겹쳐 주고 프론트가 중복을 거른다
- **N+1 쿼리 피하기:** 상품 20개의 당첨을 하나씩 물으면 쿼리 21번. `findActiveClaims`는 id를 모아 한 번에 읽는다
- **보는 사람에 따라 다른 응답:** 실명은 판매자에게만, `myClaims`의 계좌와 금액은 당첨자 본인에게만

## 면접 질문 3개

1. 선착순 당첨에서 동시에 같은 댓글이 들어오면 누가 이기나요? 어떻게 보장했나요? (상품 행 FOR UPDATE, 락 잡은 순서가 당첨 순서)
2. 댓글 INSERT 전에 상품 행을 먼저 잠근 이유는? (FK 검사의 공유 락 때문에 생기는 데드락)
3. 폴링에서 "마지막 id 이후" 방식이 댓글을 놓치는 경우와 해결 방법은? (id 부여와 커밋 시점 차이, 최근 시간 겹쳐 읽기)

## 직접 해 볼 것

- `OrderMatcherTest`를 읽고 `1.니트`, `1 니트`, `1니트 주세요`가 각각 주문인지 맞혀 보기
- `CommentConcurrencyTest`에서 같은 상품에 동시에 여러 주문 댓글을 다는 테스트를 찾아 당첨이 몇 개인지 확인하기
- `toFeedProduct`에서 `view != null` 확인이 왜 필요한지 생각해 보기 (힌트: 상품의 `currentClaimId`는 있는데 `findActiveViews`가 못 찾는 경우)
