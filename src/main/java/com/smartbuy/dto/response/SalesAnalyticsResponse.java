package com.smartbuy.dto.response;

import java.math.BigDecimal;

public record SalesAnalyticsResponse(
        BigDecimal totalRevenue,
        long totalOrders,
        BigDecimal averageOrderValue,
        BigDecimal totalRefunds,
        BigDecimal netRevenue
) {
}
