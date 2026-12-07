package com.moa.global.error;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

// 컨트롤러와 서비스에서 던진 예외를 JSON 에러 응답으로 바꾸는 곳.
// 서비스는 상태 코드를 몰라도 되고 ApiException(ErrorCode)만 던지면 된다
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiException(ApiException e) {
        return toResponse(e.getErrorCode());
    }

    // 데드락이나 락 대기 시간 초과 (CannotAcquireLockException 포함). DB가 트랜잭션을 되돌려서 바뀐 것이 없다.
    // 서버 버그가 아니라 요청끼리 경쟁한 것이라 500 대신 409를 주고 다시 보내게 한다.
    // 드물게 [입금 안 됨]의 차순위 승계가 여기로 온다 (claim-implementation-notes 5번)
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleLockFailure(PessimisticLockingFailureException e) {
        return toResponse(ErrorCode.LOCK_CONFLICT);
    }

    // @Valid 검증 실패. 어떤 필드가 왜 틀렸는지 fieldErrors에 담는다 (필드마다 첫 이유 하나만)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fieldError : e.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        ErrorCode errorCode = ErrorCode.INVALID_INPUT;
        return ResponseEntity.status(errorCode.getStatus())
                .body(new ErrorResponse(errorCode.name(), errorCode.getMessage(), fieldErrors));
    }

    // 본문 JSON이 깨졌거나 타입이 안 맞을 때
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException e) {
        return toResponse(ErrorCode.INVALID_INPUT);
    }

    // 설정한 multipart 크기(spring.servlet.multipart)를 넘으면 컨트롤러에 오기 전에 여기로 온다
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        return toResponse(ErrorCode.IMAGE_TOO_LARGE);
    }

    // multipart 요청에 file 파트가 없을 때
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorResponse> handleMissingPart(MissingServletRequestPartException e) {
        return toResponse(ErrorCode.INVALID_INPUT);
    }

    // 에러 코드 하나로 상태 코드와 본문({code, message})을 함께 만든다
    private ResponseEntity<ErrorResponse> toResponse(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.getStatus()).body(ErrorResponse.of(errorCode));
    }
}
