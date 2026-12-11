package com.questionbank.common;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        var errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of("field", error.getField(),
                        "message", error.getDefaultMessage() == null ? "Invalid value" : error.getDefaultMessage()))
                .toList();
        return handleExceptionInternal(exception,
                new ApiResponse<>("VALIDATION_FAILED", "Request validation failed", errors),
                headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (!(body instanceof ApiResponse<?>)) {
            if (status.is5xxServerError()) {
                LOG.error("Request processing failed", exception);
            }
            HttpStatus httpStatus = HttpStatus.resolve(status.value());
            body = ApiResponse.error("HTTP_" + status.value(),
                    httpStatus == null ? "Request failed" : httpStatus.getReasonPhrase());
        }
        return super.handleExceptionInternal(exception, body, headers, status, request);
    }

    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    void propagateSecurityException(RuntimeException exception) {
        throw exception;
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception exception) {
        LOG.error("Unexpected request failure", exception);
        return ResponseEntity.internalServerError()
                .body(ApiResponse.error("HTTP_500", "Internal Server Error"));
    }
}
