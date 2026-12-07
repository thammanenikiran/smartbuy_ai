package com.smartbuy.dto.response;

import java.time.Instant;
import java.util.List;

public class ApiErrorResponse {

    private boolean success;
    private String errorCode;
    private String message;
    private List<String> errors;
    private String traceId;
    private String timestamp;

    public ApiErrorResponse() {
        this.success = false;
        this.timestamp = Instant.now().toString();
    }

    public ApiErrorResponse(String errorCode, String message, List<String> errors, String traceId) {
        this.success = false;
        this.errorCode = errorCode;
        this.message = message;
        this.errors = errors;
        this.traceId = traceId;
        this.timestamp = Instant.now().toString();
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public List<String> getErrors() {
        return errors;
    }

    public void setErrors(List<String> errors) {
        this.errors = errors;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }
}
