package com.questionbank.question;

import com.questionbank.common.ApiResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {
    DraftController.class, ImageController.class, ReviewController.class, QuestionBankController.class
})
class QuestionErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ApiResponse<Void>> status(ResponseStatusException failure) {
        int code = failure.getStatusCode().value();
        return ResponseEntity.status(code).body(ApiResponse.error("HTTP_" + code, failure.getReason()));
    }
}
