package com.smartbuy.health.service;

import com.smartbuy.health.dto.HealthResponse;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    public HealthResponse getHealthStatus() {

        return new HealthResponse(
                "SmartBuy AI",
                "RUNNING"
        );
    }
}
