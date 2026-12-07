# 학습 포인트 R-01. 공통 에러 처리와 이미지 (#49, D-44)

7개 파트 중 첫 파트. 동작은 그대로고 리팩토링 전후 테스트 139개가 모두 통과한다.

## 이 파트에서 익힐 것: 요청 하나가 응답이 되기까지

```
HTTP 요청
  -> (Security 필터: 로그인, 권한. 파트 3에서 봄)
  -> Controller   경로와 입력을 받는다. 일은 하지 않고 서비스에 넘긴다
  -> Service      실제 규칙을 확인하고 일을 한다. 규칙에 어긋나면 ApiException을 던진다
  -> Storage/Repository  파일이나 DB에 저장, 조회
  <- 성공이면 Controller가 돌려준 객체가 JSON 응답
  <- 예외면 GlobalExceptionHandler가 잡아서 JSON 에러 응답
```

## 코드 읽는 순서

1. `ImageController`: 메서드가 두 개뿐이다. 각각 어떤 URL이고 서비스의 무엇을 부르는지만 본다
2. `ImageService.upload`: 첫 줄 주석이 순서를 말해 준다. 크기 확인, 형식 확인, 키 만들기, 저장, 응답
3. `ImageService`의 private 메서드: `requireNotTooLarge`, `detectType`, `saveToStorage`, `typeOf`
4. `ImageStorage` 인터페이스 -> `LocalImageStorage` 구현: 서비스는 인터페이스만 안다
5. `ErrorCode`: 에러 이름, HTTP 상태, 메시지가 한 줄씩. 프로젝트의 모든 실패 경우가 여기 모여 있다
6. `GlobalExceptionHandler`: 어떤 예외가 어떤 ErrorCode가 되는지. 모두 `toResponse`로 끝난다

## 무엇을 바꿨나 (커밋 순서)

| 커밋 | 바꾼 것 | 왜 |
|---|---|---|
| 1 | `ErrorCode`, `ApiException`의 getter, 생성자를 Lombok으로 | 에러 목록 아래에 반복 코드가 붙어 있었다 |
| 2 | 이미지 컨트롤러, 서비스, `ImageType`도 Lombok으로 | 같은 이유 |
| 3 | 핸들러마다 반복되던 `ResponseEntity.status(...).body(...)`를 `toResponse` 하나로, 핸들러마다 "언제 오는지" 주석 | 같은 줄이 5번 있으면 "다른 점"이 안 보인다. 이제 각 핸들러의 차이는 ErrorCode 하나뿐인 게 바로 보인다 |
| 4 | `upload`와 `load`의 단계를 이름 있는 메서드로 | 공개 메서드가 "무엇을" 하는지만 말하고, "어떻게"는 private 메서드에 둔다 |

## 핵심 개념

- **`@RestControllerAdvice`와 `@ExceptionHandler`:** 컨트롤러에서 빠져나온 예외를 한곳에서 잡아 응답으로 바꾼다. 그래서 서비스는 HTTP 상태 코드를 몰라도 되고 `throw new ApiException(ErrorCode.X)`만 하면 된다
- **ErrorCode enum:** 실패의 종류를 한곳에 모아 이름, 상태, 메시지를 같이 관리한다. 프론트는 `code` 문자열로 분기한다
- **404로 숨기기:** `ADDRESS_NOT_FOUND`, `POST_NOT_FOUND`, `CLAIM_NOT_FOUND`는 "남의 것"과 "없는 것"에 같은 응답을 준다. 403을 주면 그 id가 있다는 걸 알려 주게 된다 (D-34)
- **409로 다시 시도:** 데드락은 서버 버그가 아니라 경쟁이다. DB가 되돌렸으니 다시 보내면 된다 (`LOCK_CONFLICT`)
- **인터페이스로 저장소 숨기기:** `ImageService`는 `ImageStorage`만 안다. 로컬 디스크를 S3로 바꿔도 서비스 코드는 그대로다 (D-17, ADR-009)
- **매직 넘버로 파일 형식 판단:** 파일 이름과 Content-Type은 클라이언트가 마음대로 바꿀 수 있어서, 파일 앞 바이트를 직접 본다
- **서버가 파일 이름을 정함:** 키는 UUID + 확장자. 사용자가 보낸 이름을 쓰면 `../`로 폴더 밖에 쓰는 경로 조작 공격이 가능하다. `LocalImageStorage.resolve`가 한 번 더 막는다
- **Lombok `@Getter`, `@RequiredArgsConstructor`:** 컴파일할 때 getter와 `final` 필드 생성자를 만들어 준다. enum에도 쓸 수 있다

## 면접 질문 3개

1. 예외 처리를 각 컨트롤러가 아니라 `@RestControllerAdvice` 한곳에서 하는 이유는? (응답 형식 통일, 서비스가 HTTP를 몰라도 됨, 중복 제거)
2. 남의 리소스를 요청했을 때 403 대신 404를 준 이유는? (리소스가 있다는 사실 자체를 숨김)
3. 업로드 파일의 형식을 확장자나 Content-Type이 아니라 매직 넘버로 판단한 이유와, 파일 이름을 서버가 정한 이유는? (클라이언트 값은 위조 가능, 경로 조작 방지)

## 직접 해 볼 것

- `ImageIntegrationTest.rejectInvalidType`를 읽고, 요청이 어떤 메서드를 거쳐 어떤 ErrorCode로 끝나는지 위 흐름도에 따라 따라가 보기
- 이미지 업로드 요청을 판매자가 아닌 구매자가 보내면 왜 403인지 찾아보기 (`buyerCannotUpload`, 힌트: 서비스가 아니라 `SecurityConfig`. 파트 3 예고)
- `ErrorCode`에서 409(CONFLICT)인 것들을 골라 "왜 400이 아니라 409인지" 말해 보기
