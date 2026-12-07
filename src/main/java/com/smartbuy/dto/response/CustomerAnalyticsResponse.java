package com.smartbuy.dto.response;

public record CustomerAnalyticsResponse(
        long totalCustomers,
        long activeCustomers,
        long inactiveCustomers
) {
}
