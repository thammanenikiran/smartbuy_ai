package com.smartbuy.dto.response;

import com.smartbuy.entity.Shipment;
import com.smartbuy.entity.ShipmentTrackingEvent;

import java.time.LocalDateTime;
import java.util.List;

public record ShipmentResponse(
        Long id,
        Long orderId,
        String orderNumber,
        String trackingNumber,
        String carrierName,
        String status,
        LocalDateTime estimatedDeliveryDate,
        LocalDateTime deliveredAt,
        List<TrackingEventResponse> events
) {
    public record TrackingEventResponse(
            String status,
            String location,
            String description,
            String timestamp
    ) {
    }

    public static ShipmentResponse fromEntity(Shipment s) {
        List<TrackingEventResponse> events = s.getTrackingEvents().stream()
                .map(e -> new TrackingEventResponse(
                        e.getStatus().name(),
                        e.getLocation(),
                        e.getDescription(),
                        e.getTimestamp().toString()
                ))
                .toList();

        return new ShipmentResponse(
                s.getId(),
                s.getOrder().getId(),
                s.getOrder().getOrderNumber(),
                s.getTrackingNumber(),
                s.getCarrierName(),
                s.getStatus().name(),
                s.getEstimatedDeliveryDate(),
                s.getDeliveredAt(),
                events
        );
    }
}
