package com.smartbuy.dto.response;

public record DeliveryAnalyticsResponse(
        long totalShipments,
        long deliveredShipments,
        long inTransitShipments,
        long failedShipments,
        long totalReturnRequests
) {
}
