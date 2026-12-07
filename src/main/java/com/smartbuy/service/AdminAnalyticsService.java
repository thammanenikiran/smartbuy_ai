package com.smartbuy.service;

import com.smartbuy.dto.response.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface AdminAnalyticsService {

    DashboardSummaryResponse getDashboardSummary();

    SalesAnalyticsResponse getSalesAnalytics();

    CustomerAnalyticsResponse getCustomerAnalytics();

    DeliveryAnalyticsResponse getDeliveryAnalytics();

    Page<AuditLogResponse> getAuditLogs(Pageable pageable);
}
