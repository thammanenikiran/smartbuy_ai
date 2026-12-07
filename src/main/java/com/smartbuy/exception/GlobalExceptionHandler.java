package com.smartbuy.exception;

import com.smartbuy.dto.response.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private String currentTraceId() {
        String cid = MDC.get("correlationId");
        return (cid != null && !cid.isBlank()) ? cid : UUID.randomUUID().toString();
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationErrors(
            MethodArgumentNotValidException ex, HttpServletRequest request) {

        List<String> errors = new ArrayList<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.add(fieldError.getField() + ": " + fieldError.getDefaultMessage());
        }

        String traceId = currentTraceId();
        ApiErrorResponse response = new ApiErrorResponse(
                "VALIDATION_ERROR",
                "Request validation failed",
                errors,
                traceId
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleResourceNotFound(
            ResourceNotFoundException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        ApiErrorResponse response = new ApiErrorResponse(
                "NOT_FOUND",
                ex.getMessage(),
                List.of(ex.getMessage()),
                traceId
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateResource(
            DuplicateResourceException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        log.warn("Duplicate resource conflict [traceId={}, path={}]", traceId, request.getRequestURI());
        ApiErrorResponse response = new ApiErrorResponse(
                "CONFLICT",
                ex.getMessage(),
                List.of(ex.getMessage()),
                traceId
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<ApiErrorResponse> handleInsufficientStock(
            InsufficientStockException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        log.warn("Insufficient stock [traceId={}, path={}]", traceId, request.getRequestURI());
        ApiErrorResponse response = new ApiErrorResponse(
                "INSUFFICIENT_STOCK",
                ex.getMessage(),
                List.of(ex.getMessage()),
                traceId
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(InvalidOperationException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidOperation(
            InvalidOperationException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        log.warn("Invalid operation [traceId={}, path={}]", traceId, request.getRequestURI());
        ApiErrorResponse response = new ApiErrorResponse(
                "INVALID_OPERATION",
                ex.getMessage(),
                List.of(ex.getMessage()),
                traceId
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(PaymentException.class)
    public ResponseEntity<ApiErrorResponse> handlePaymentException(
            PaymentException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        log.warn("Payment operation rejected [traceId={}, path={}]", traceId, request.getRequestURI());
        ApiErrorResponse response = new ApiErrorResponse(
                "PAYMENT_ERROR",
                ex.getMessage(),
                List.of(ex.getMessage()),
                traceId
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(RateLimitException.class)
    public ResponseEntity<ApiErrorResponse> handleRateLimit(
            RateLimitException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        log.warn("Security rate limit triggered [traceId={}, path={}]", traceId, request.getRequestURI());
        ApiErrorResponse response = new ApiErrorResponse(
                "RATE_LIMIT_EXCEEDED",
                ex.getMessage(),
                List.of(ex.getMessage()),
                traceId
        );
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(response);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatus(
            ResponseStatusException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        String reason = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        if (ex.getStatusCode().is5xxServerError()) {
            log.error("Server error response [traceId={}, status={}, path={}]",
                    traceId, ex.getStatusCode().value(), request.getRequestURI());
        } else if (ex.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()
                || ex.getStatusCode().value() == HttpStatus.FORBIDDEN.value()) {
            log.warn("Security response [traceId={}, status={}, path={}]",
                    traceId, ex.getStatusCode().value(), request.getRequestURI());
        }
        ApiErrorResponse response = new ApiErrorResponse(
                ex.getStatusCode().toString(),
                reason,
                List.of(reason),
                traceId
        );
        return ResponseEntity.status(ex.getStatusCode()).body(response);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        log.warn("Access denied [traceId={}, method={}, path={}]",
                traceId, request.getMethod(), request.getRequestURI());
        ApiErrorResponse response = new ApiErrorResponse(
                "ACCESS_DENIED",
                "Access denied: you do not have permission to access this resource",
                List.of("Access denied"),
                traceId
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthenticationException(
            AuthenticationException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        log.warn("Authentication error [traceId={}, method={}, path={}]",
                traceId, request.getMethod(), request.getRequestURI());
        ApiErrorResponse response = new ApiErrorResponse(
                "UNAUTHORIZED",
                "Authentication failed: invalid or missing credentials",
                List.of("Unauthorized"),
                traceId
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableMessage(
            HttpMessageNotReadableException ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        ApiErrorResponse response = new ApiErrorResponse(
                "BAD_REQUEST",
                "Malformed JSON request body or invalid field value",
                List.of("Malformed request body"),
                traceId
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler({
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            PropertyReferenceException.class,
            InvalidDataAccessApiUsageException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadRequestParams(
            Exception ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        String safeMessage = (ex instanceof InvalidDataAccessApiUsageException || ex instanceof PropertyReferenceException)
                ? "Invalid sort or query parameter"
                : ex.getMessage();
        ApiErrorResponse response = new ApiErrorResponse(
                "BAD_REQUEST",
                safeMessage,
                List.of(safeMessage),
                traceId
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleGeneralException(
            Exception ex, HttpServletRequest request) {

        String traceId = currentTraceId();
        log.error("Unhandled exception [traceId={}, path={}]: {}", traceId, request.getRequestURI(), ex.getMessage());

        ApiErrorResponse response = new ApiErrorResponse(
                "INTERNAL_SERVER_ERROR",
                "An unexpected error occurred. Please contact support with trace ID: " + traceId,
                List.of("Internal error"),
                traceId
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }
}
