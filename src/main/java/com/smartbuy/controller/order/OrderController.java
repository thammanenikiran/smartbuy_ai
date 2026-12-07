package com.smartbuy.controller.order;

import com.smartbuy.dto.request.CheckoutRequest;
import com.smartbuy.dto.request.ReturnCreateRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.OrderResponse;
import com.smartbuy.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders", description = "Customer Order Placement, History, and Lifecycle APIs")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/checkout")
    @Operation(summary = "Checkout shopping cart and create order")
    public ResponseEntity<ApiResponse<OrderResponse>> checkout(
            Authentication authentication,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String headerIdempotencyKey,
            @Valid @RequestBody CheckoutRequest request) {
        if ((request.getIdempotencyKey() == null || request.getIdempotencyKey().isBlank())
                && headerIdempotencyKey != null && !headerIdempotencyKey.isBlank()) {
            request.setIdempotencyKey(headerIdempotencyKey.trim());
        }
        OrderResponse order = orderService.checkout(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Order placed successfully", order));
    }

    @GetMapping
    @Operation(summary = "View current customer's order history (Paginated)")
    public ResponseEntity<ApiResponse<Page<OrderResponse>>> getOrders(
            Authentication authentication,
            @PageableDefault(size = 10, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getUserOrders(authentication.getName(), pageable)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "View detailed order information")
    public ResponseEntity<ApiResponse<OrderResponse>> getOrderById(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getOrderById(authentication.getName(), id)));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an order and release reserved stock")
    public ResponseEntity<ApiResponse<OrderResponse>> cancelOrder(
            Authentication authentication,
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        String reason = (body != null && body.containsKey("reason")) ? body.get("reason") : "Customer requested cancellation";
        return ResponseEntity.ok(ApiResponse.ok(
                "Order cancelled successfully",
                orderService.cancelOrder(authentication.getName(), id, reason)
        ));
    }

    @PostMapping("/{id}/returns")
    @Operation(summary = "Request a return for a delivered order")
    public ResponseEntity<ApiResponse<OrderResponse>> requestReturn(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody ReturnCreateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Return request submitted successfully",
                orderService.requestReturn(authentication.getName(), id, request)
        ));
    }
}
