package com.smartbuy.health.dto;

public class HealthResponse {

    private String application;
    private String status;

    public HealthResponse(String application, String status) {
        this.application = application;
        this.status = status;
    }

    public String getApplication() {
        return application;
    }

    public String getStatus() {
        return status;
    }
}
