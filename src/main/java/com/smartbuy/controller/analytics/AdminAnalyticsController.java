package com.smartbuy.controller.analytics;

import com.smartbuy.dto.response.*;
import com.smartbuy.recommendation.dto.RecommendationMetricsResponse;
import com.smartbuy.recommendation.evaluation.OfflineEvaluationReport;
import com.smartbuy.recommendation.evaluation.OfflineRecommendationEvaluator;
import com.smartbuy.recommendation.service.RecommendationService;
import com.smartbuy.service.AdminAnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Dashboard & Analytics", description = "Real database-derived operational metrics and analytics")
public class AdminAnalyticsController {

    private final AdminAnalyticsService analyticsService;
    private final RecommendationService recommendationService;

    @Autowired(required = false)
    private OfflineRecommendationEvaluator offlineEvaluator;

    public AdminAnalyticsController(
            AdminAnalyticsService analyticsService,
            RecommendationService recommendationService) {
        this.analyticsService = analyticsService;
        this.recommendationService = recommendationService;
    }

    @GetMapping("/dashboard")
    @Operation(summary = "High-level KPI dashboard summary")
    public ResponseEntity<ApiResponse<DashboardSummaryResponse>> getDashboard() {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getDashboardSummary()));
    }

    @GetMapping("/analytics/sales")
    @Operation(summary = "Sales revenue and order performance analytics")
    public ResponseEntity<ApiResponse<SalesAnalyticsResponse>> getSalesAnalytics() {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getSalesAnalytics()));
    }

    @GetMapping("/analytics/customers")
    @Operation(summary = "Customer acquisition and engagement analytics")
    public ResponseEntity<ApiResponse<CustomerAnalyticsResponse>> getCustomerAnalytics() {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getCustomerAnalytics()));
    }

    @GetMapping("/analytics/delivery")
    @Operation(summary = "Fulfillment and delivery efficiency analytics")
    public ResponseEntity<ApiResponse<DeliveryAnalyticsResponse>> getDeliveryAnalytics() {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getDeliveryAnalytics()));
    }

    @GetMapping("/analytics/recommendations")
    @Operation(summary = "AI Recommendation engine performance & CTR analytics")
    public ResponseEntity<ApiResponse<RecommendationMetricsResponse>> getRecommendationAnalytics() {
        return ResponseEntity.ok(ApiResponse.ok(recommendationService.getEvaluationMetrics()));
    }

    @GetMapping("/analytics/recommendations/offline")
    @Operation(summary = "Offline chronological algorithm evaluation report from real DB interactions")
    public ResponseEntity<ApiResponse<OfflineEvaluationReport>> getOfflineRecommendationEvaluation() {
        if (offlineEvaluator == null) {
            return ResponseEntity.ok(ApiResponse.ok(new OfflineEvaluationReport(
                    false, "REAL_DATABASE", 0, 0, 0, 0, null, java.util.List.of(),
                    "Offline evaluator is unavailable in this configuration."
            )));
        }
        return ResponseEntity.ok(ApiResponse.ok(offlineEvaluator.evaluateLiveDatabase()));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Audit logs of administrative actions (Paginated)")
    public ResponseEntity<ApiResponse<Page<AuditLogResponse>>> getAuditLogs(
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(analyticsService.getAuditLogs(pageable)));
    }
}
