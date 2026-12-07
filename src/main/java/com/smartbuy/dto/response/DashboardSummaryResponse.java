package com.smartbuy.dto.response;

import java.math.BigDecimal;

public record DashboardSummaryResponse(
        BigDecimal totalRevenue,
        long totalOrders,
        long totalCustomers,
        long totalProducts,
        long lowStockCount,
        long pendingOrders,
        long openComplaints
) {
}
