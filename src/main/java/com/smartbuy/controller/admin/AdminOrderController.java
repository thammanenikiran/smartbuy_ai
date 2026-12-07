package com.smartbuy.controller.admin;

import com.smartbuy.dto.request.OrderStatusUpdateRequest;
import com.smartbuy.dto.request.ShipmentCreateRequest;
import com.smartbuy.dto.request.ShipmentStatusUpdateRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.OrderResponse;
import com.smartbuy.dto.response.ShipmentResponse;
import com.smartbuy.service.DeliveryService;
import com.smartbuy.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Orders & Shipments", description = "Administrator Order and Shipment Fulfillment Management")
public class AdminOrderController {

    private final OrderService orderService;
    private final DeliveryService deliveryService;

    public AdminOrderController(OrderService orderService, DeliveryService deliveryService) {
        this.orderService = orderService;
        this.deliveryService = deliveryService;
    }

    @GetMapping("/orders")
    @Operation(summary = "List all customer orders (Paginated)")
    public ResponseEntity<ApiResponse<Page<OrderResponse>>> getAllOrders(
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getAllOrders(pageable)));
    }

    @GetMapping("/orders/{id}")
    @Operation(summary = "Get order details by ID")
    public ResponseEntity<ApiResponse<OrderResponse>> getOrderById(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getOrderById(authentication.getName(), id)));
    }

    @PatchMapping("/orders/{id}/status")
    @Operation(summary = "Update order status (Controlled transition)")
    public ResponseEntity<ApiResponse<OrderResponse>> updateOrderStatus(
            @PathVariable Long id,
            Authentication authentication,
            @Valid @RequestBody OrderStatusUpdateRequest request) {
        OrderResponse updated = orderService.updateOrderStatus(id, request, authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok("Order status updated successfully", updated));
    }

    @PostMapping("/shipments")
    @Operation(summary = "Create shipment and generate tracking number")
    public ResponseEntity<ApiResponse<ShipmentResponse>> createShipment(
            Authentication authentication,
            @Valid @RequestBody ShipmentCreateRequest request) {
        ShipmentResponse created = deliveryService.createShipment(request, authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Shipment created successfully", created));
    }

    @PatchMapping("/shipments/{id}/status")
    @Operation(summary = "Update shipment delivery status & timeline event")
    public ResponseEntity<ApiResponse<ShipmentResponse>> updateShipmentStatus(
            @PathVariable Long id,
            Authentication authentication,
            @Valid @RequestBody ShipmentStatusUpdateRequest request) {
        ShipmentResponse updated = deliveryService.updateShipmentStatus(id, request, authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok("Shipment status updated successfully", updated));
    }
}
