package com.smartbuy.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class ReturnCreateRequest {

    @NotBlank(message = "Reason for return is required")
    @Size(min = 5, max = 500, message = "Return reason must be between 5 and 500 characters")
    private String reason;

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
