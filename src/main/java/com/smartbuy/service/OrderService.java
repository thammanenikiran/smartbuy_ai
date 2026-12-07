package com.smartbuy.service;

import com.smartbuy.dto.request.CheckoutRequest;
import com.smartbuy.dto.request.OrderStatusUpdateRequest;
import com.smartbuy.dto.request.ReturnCreateRequest;
import com.smartbuy.dto.response.OrderResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface OrderService {

    OrderResponse checkout(String userEmail, CheckoutRequest request);

    OrderResponse getOrderById(String userEmail, Long orderId);

    Page<OrderResponse> getUserOrders(String userEmail, Pageable pageable);

    OrderResponse cancelOrder(String userEmail, Long orderId, String reason);

    OrderResponse requestReturn(String userEmail, Long orderId, ReturnCreateRequest request);

    Page<OrderResponse> getAllOrders(Pageable pageable);

    OrderResponse updateOrderStatus(Long orderId, OrderStatusUpdateRequest request, String adminEmail);
}
