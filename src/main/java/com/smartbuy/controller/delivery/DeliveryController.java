package com.smartbuy.controller.delivery;

import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.ShipmentResponse;
import com.smartbuy.service.DeliveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@Tag(name = "Delivery Tracking", description = "Shipment and Courier Tracking APIs")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @GetMapping("/api/orders/{id}/tracking")
    @Operation(summary = "Track delivery timeline for an order")
    public ResponseEntity<ApiResponse<ShipmentResponse>> getOrderTracking(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(deliveryService.getShipmentByOrderId(authentication.getName(), id)));
    }

    @GetMapping("/api/shipments/{id}")
    @Operation(summary = "Get shipment details by ID")
    public ResponseEntity<ApiResponse<ShipmentResponse>> getShipmentById(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(deliveryService.getShipmentById(authentication.getName(), id)));
    }
}
