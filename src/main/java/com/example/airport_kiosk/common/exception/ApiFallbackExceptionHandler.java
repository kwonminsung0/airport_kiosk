package com.example.airport_kiosk.common.exception;

import com.example.airport_kiosk.common.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 컨트롤러를 찾기 전에 나는 예외(없는 주소, 지원하지 않는 메서드)를 키오스크 API 형식 { code, message }로 바꾼다.
 * GlobalExceptionHandler는 checkin·bagdrop 패키지의 컨트롤러에만 적용되어, 컨트롤러가 정해지지 않은 이 예외들은 받지 못한다.
 * /api/ 주소만 바꾸고, 화면·가상 항공사 주소는 다시 던져 Spring 기본 처리에 맡긴다.
 */
@RestControllerAdvice
public class ApiFallbackExceptionHandler {

    private static final String API_PREFIX = "/api/";

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NoResourceFoundException e, HttpServletRequest request)
            throws NoResourceFoundException {
        if (!isApi(request)) {
            throw e;
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body(errorBody(HttpStatus.NOT_FOUND));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowed(
            HttpRequestMethodNotSupportedException e, HttpServletRequest request)
            throws HttpRequestMethodNotSupportedException {
        if (!isApi(request)) {
            throw e;
        }
        // 405 응답에는 쓸 수 있는 메서드를 Allow 헤더로 알려야 한다 (HTTP 표준)
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .allow(e.getSupportedHttpMethods().toArray(HttpMethod[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .body(errorBody(HttpStatus.METHOD_NOT_ALLOWED));
    }

    private boolean isApi(HttpServletRequest request) {
        return request.getRequestURI().startsWith(API_PREFIX);
    }

    // GlobalExceptionHandler의 Spring 표준 4xx 처리와 같게, code는 HTTP 상태 이름, 문구는 입력값 확인 안내로 한다
    private ErrorResponse errorBody(HttpStatus status) {
        return new ErrorResponse(status.name(), ErrorCode.INVALID_INPUT.getMessage());
    }
}
