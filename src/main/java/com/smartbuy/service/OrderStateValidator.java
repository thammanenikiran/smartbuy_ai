package com.smartbuy.service;

import com.smartbuy.entity.Order;
import com.smartbuy.exception.InvalidOperationException;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
public class OrderStateValidator {

    private static final Map<Order.OrderStatus, Set<Order.OrderStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(Order.OrderStatus.PENDING_PAYMENT, Set.of(Order.OrderStatus.CONFIRMED, Order.OrderStatus.CANCELLED)),
            Map.entry(Order.OrderStatus.CONFIRMED, Set.of(Order.OrderStatus.PROCESSING, Order.OrderStatus.CANCELLED)),
            Map.entry(Order.OrderStatus.PROCESSING, Set.of(Order.OrderStatus.PACKED, Order.OrderStatus.CANCELLED)),
            Map.entry(Order.OrderStatus.PACKED, Set.of(Order.OrderStatus.SHIPPED, Order.OrderStatus.CANCELLED)),
            Map.entry(Order.OrderStatus.SHIPPED, Set.of(Order.OrderStatus.OUT_FOR_DELIVERY, Order.OrderStatus.DELIVERY_FAILED)),
            Map.entry(Order.OrderStatus.OUT_FOR_DELIVERY, Set.of(Order.OrderStatus.DELIVERED, Order.OrderStatus.DELIVERY_FAILED)),
            Map.entry(Order.OrderStatus.DELIVERY_FAILED, Set.of(Order.OrderStatus.OUT_FOR_DELIVERY, Order.OrderStatus.RETURNED)),
            Map.entry(Order.OrderStatus.DELIVERED, Set.of(Order.OrderStatus.RETURN_REQUESTED)),
            Map.entry(Order.OrderStatus.RETURN_REQUESTED, Set.of(Order.OrderStatus.RETURNED, Order.OrderStatus.DELIVERED)),
            Map.entry(Order.OrderStatus.CANCELLED, Set.of()),
            Map.entry(Order.OrderStatus.RETURNED, Set.of())
    );

    public void validateTransition(Order.OrderStatus from, Order.OrderStatus to) {
        if (from == to) {
            return;
        }

        Set<Order.OrderStatus> allowed = ALLOWED_TRANSITIONS.get(from);
        if (allowed == null || !allowed.contains(to)) {
            throw new InvalidOperationException("Invalid order status transition from " + from + " to " + to);
        }
    }
}
