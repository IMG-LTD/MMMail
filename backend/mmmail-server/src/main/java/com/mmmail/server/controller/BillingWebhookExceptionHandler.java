package com.mmmail.server.controller;

import com.mmmail.common.exception.ErrorCode;
import com.mmmail.common.model.Result;
import com.mmmail.server.commercial.BillingWebhookProcessingException;
import com.mmmail.server.commercial.BillingWebhookVerificationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = BillingWebhookController.class)
public class BillingWebhookExceptionHandler {

    @ExceptionHandler(BillingWebhookVerificationException.class)
    public ResponseEntity<Result<Void>> handleBillingWebhookVerification(
            BillingWebhookVerificationException ex
    ) {
        String message = "billing webhook verification failed: reason=" + ex.reason();
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(Result.failure(ErrorCode.INVALID_ARGUMENT.getCode(), message));
    }

    @ExceptionHandler(BillingWebhookProcessingException.class)
    public ResponseEntity<Result<Void>> handleBillingWebhookProcessing(
            BillingWebhookProcessingException ex
    ) {
        String message = "billing webhook processing failed: reason=" + ex.reason();
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(Result.failure(ErrorCode.INVALID_ARGUMENT.getCode(), message));
    }
}
