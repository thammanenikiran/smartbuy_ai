package com.smartbuy.service.impl;

import com.smartbuy.dto.request.ShipmentCreateRequest;
import com.smartbuy.dto.request.ShipmentStatusUpdateRequest;
import com.smartbuy.dto.response.ShipmentResponse;
import com.smartbuy.entity.InventoryMovement;
import com.smartbuy.entity.Order;
import com.smartbuy.entity.OrderItem;
import com.smartbuy.entity.OrderStatusHistory;
import com.smartbuy.entity.Product;
import com.smartbuy.entity.Shipment;
import com.smartbuy.entity.ShipmentTrackingEvent;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.InventoryMovementRepository;
import com.smartbuy.repository.OrderRepository;
import com.smartbuy.repository.PaymentRepository;
import com.smartbuy.repository.ProductRepository;
import com.smartbuy.repository.ShipmentRepository;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.service.DeliveryService;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

@Service
public class DeliveryServiceImpl implements DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryServiceImpl.class);

    private final ShipmentRepository shipmentRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final PaymentRepository paymentRepository;
    private final ProductRepository productRepository;
    private final InventoryMovementRepository inventoryMovementRepository;

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    public DeliveryServiceImpl(
            ShipmentRepository shipmentRepository,
            OrderRepository orderRepository,
            UserRepository userRepository,
            PaymentRepository paymentRepository,
            ProductRepository productRepository,
            InventoryMovementRepository inventoryMovementRepository) {
        this.shipmentRepository = shipmentRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.paymentRepository = paymentRepository;
        this.productRepository = productRepository;
        this.inventoryMovementRepository = inventoryMovementRepository;
    }

    private User getUserByEmail(String email) {
        return userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }

    @Override
    @Transactional
    public ShipmentResponse createShipment(ShipmentCreateRequest request, String adminEmail) {
        Order order = orderRepository.findById(request.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with ID: " + request.getOrderId()));

        if (order.getStatus() != Order.OrderStatus.CONFIRMED
                && order.getStatus() != Order.OrderStatus.PROCESSING
                && order.getStatus() != Order.OrderStatus.PACKED) {
            throw new InvalidOperationException("Cannot create shipment for order in status: " + order.getStatus());
        }

        if (shipmentRepository.findByOrder(order).isPresent()) {
            throw new DuplicateResourceException("Shipment already exists for order " + order.getOrderNumber());
        }

        String trackingNumber = "SBX-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();

        Shipment shipment = new Shipment();
        shipment.setOrder(order);
        shipment.setTrackingNumber(trackingNumber);
        shipment.setCarrierName(request.getCarrierName() != null ? request.getCarrierName() : "SmartBuy Express");
        shipment.setStatus(Shipment.ShipmentStatus.LABEL_CREATED);
        shipment.setEstimatedDeliveryDate(LocalDateTime.now().plusDays(request.getEstimatedDeliveryDays()));

        ShipmentTrackingEvent initialEvent = new ShipmentTrackingEvent(
                shipment,
                Shipment.ShipmentStatus.LABEL_CREATED,
                "SmartBuy Fulfillment Center",
                "Shipping label created. Package is ready for pickup."
        );
        shipment.getTrackingEvents().add(initialEvent);

        Shipment saved = shipmentRepository.save(shipment);

        // Update order status to PROCESSING/PACKED
        if (order.getStatus() == Order.OrderStatus.CONFIRMED) {
            order.setStatus(Order.OrderStatus.PROCESSING);
            order.getStatusHistory().add(new OrderStatusHistory(
                    order,
                    Order.OrderStatus.CONFIRMED,
                    Order.OrderStatus.PROCESSING,
                    "Shipment created with tracking " + trackingNumber,
                    adminEmail
            ));
            orderRepository.save(order);
        }

        return ShipmentResponse.fromEntity(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentResponse getShipmentByOrderId(String userEmail, Long orderId) {
        User user = getUserByEmail(userEmail);
        Order order;
        if (user.getRole() == Role.ADMIN) {
            order = orderRepository.findById(orderId)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found with ID: " + orderId));
        } else {
            order = orderRepository.findByIdAndUser(orderId, user)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found or does not belong to you"));
        }

        Shipment shipment = shipmentRepository.findByOrder(order)
                .orElseThrow(() -> new ResourceNotFoundException("No shipment created yet for order: " + order.getOrderNumber()));

        return ShipmentResponse.fromEntity(shipment);
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentResponse getShipmentById(String userEmail, Long id) {
        User user = getUserByEmail(userEmail);
        Shipment shipment = shipmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found with ID: " + id));
        if (user.getRole() != Role.ADMIN && !shipment.getOrder().getUser().getId().equals(user.getId())) {
            throw new ResourceNotFoundException("Shipment not found or does not belong to you");
        }
        return ShipmentResponse.fromEntity(shipment);
    }

    @Override
    @Transactional
    public ShipmentResponse updateShipmentStatus(Long shipmentId, ShipmentStatusUpdateRequest request, String actorEmail) {
        Shipment shipment = shipmentRepository.findById(shipmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found with ID: " + shipmentId));

        shipment.setStatus(request.getStatus());

        ShipmentTrackingEvent event = new ShipmentTrackingEvent(
                shipment,
                request.getStatus(),
                request.getLocation(),
                request.getDescription() != null ? request.getDescription() : "Status updated to " + request.getStatus()
        );
        shipment.getTrackingEvents().add(event);

        Order order = shipment.getOrder();

        // Fulfill reserved inventory if shipping/delivering an order not yet deducted
        if ((request.getStatus() == Shipment.ShipmentStatus.PICKED_UP
                || request.getStatus() == Shipment.ShipmentStatus.IN_TRANSIT
                || request.getStatus() == Shipment.ShipmentStatus.OUT_FOR_DELIVERY
                || request.getStatus() == Shipment.ShipmentStatus.DELIVERED)
                && (order.getStatus() == Order.OrderStatus.CONFIRMED
                || order.getStatus() == Order.OrderStatus.PROCESSING
                || order.getStatus() == Order.OrderStatus.PACKED)) {
            for (OrderItem item : order.getItems()) {
                Product p = item.getProduct();
                if (p != null) {
                    p.setStockQuantity(Math.max(0, p.getStockQuantity() - item.getQuantity()));
                    p.setReservedStock(Math.max(0, p.getReservedStock() - item.getQuantity()));
                    productRepository.save(p);

                    inventoryMovementRepository.save(new InventoryMovement(
                            p,
                            -item.getQuantity(),
                            InventoryMovement.MovementType.ORDER_FULFILLMENT,
                            order.getOrderNumber(),
                            "Fulfilled via shipment " + shipment.getTrackingNumber(),
                            actorEmail
                    ));
                }
            }
            if (request.getStatus() == Shipment.ShipmentStatus.PICKED_UP
                    || request.getStatus() == Shipment.ShipmentStatus.IN_TRANSIT) {
                Order.OrderStatus from = order.getStatus();
                order.setStatus(Order.OrderStatus.SHIPPED);
                order.getStatusHistory().add(new OrderStatusHistory(
                        order,
                        from,
                        Order.OrderStatus.SHIPPED,
                        "Shipment " + shipment.getTrackingNumber() + " dispatched (" + request.getLocation() + ")",
                        actorEmail
                ));
                orderRepository.save(order);
            }
        }

        if (request.getStatus() == Shipment.ShipmentStatus.DELIVERED) {
            shipment.setDeliveredAt(LocalDateTime.now());
            if (order.getStatus() != Order.OrderStatus.DELIVERED) {
                Order.OrderStatus from = order.getStatus();
                order.setStatus(Order.OrderStatus.DELIVERED);
                if ("COD".equalsIgnoreCase(order.getPaymentMethod())) {
                    order.setPaymentStatus(Order.PaymentStatus.PAID);
                    paymentRepository.findByOrder(order).ifPresent(payment -> {
                        payment.setStatus(Order.PaymentStatus.PAID);
                        paymentRepository.save(payment);
                    });
                }
                order.getStatusHistory().add(new OrderStatusHistory(
                        order,
                        from,
                        Order.OrderStatus.DELIVERED,
                        "Delivered to customer (" + request.getLocation() + ")",
                        actorEmail
                ));
                orderRepository.save(order);
            }
        } else if (request.getStatus() == Shipment.ShipmentStatus.OUT_FOR_DELIVERY) {
            if (order.getStatus() != Order.OrderStatus.OUT_FOR_DELIVERY) {
                Order.OrderStatus from = order.getStatus();
                order.setStatus(Order.OrderStatus.OUT_FOR_DELIVERY);
                order.getStatusHistory().add(new OrderStatusHistory(
                        order,
                        from,
                        Order.OrderStatus.OUT_FOR_DELIVERY,
                        "Out for delivery (" + request.getLocation() + ")",
                        actorEmail
                ));
                orderRepository.save(order);
            }
        } else if (request.getStatus() == Shipment.ShipmentStatus.DELIVERY_FAILED) {
            if (order.getStatus() != Order.OrderStatus.DELIVERY_FAILED) {
                Order.OrderStatus from = order.getStatus();
                order.setStatus(Order.OrderStatus.DELIVERY_FAILED);
                order.getStatusHistory().add(new OrderStatusHistory(
                        order,
                        from,
                        Order.OrderStatus.DELIVERY_FAILED,
                        "Delivery attempt failed (" + request.getLocation() + ")",
                        actorEmail
                ));
                orderRepository.save(order);
            }
        } else if (request.getStatus() == Shipment.ShipmentStatus.RETURNED) {
            if (order.getStatus() != Order.OrderStatus.RETURNED) {
                Order.OrderStatus from = order.getStatus();
                order.setStatus(Order.OrderStatus.RETURNED);
                order.getStatusHistory().add(new OrderStatusHistory(
                        order,
                        from,
                        Order.OrderStatus.RETURNED,
                        "Shipment returned (" + request.getLocation() + ")",
                        actorEmail
                ));
                orderRepository.save(order);
            }
        }

        Shipment savedShipment = shipmentRepository.save(shipment);
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.delivery.status.updates", "status", request.getStatus().name()).increment();
        }
        log.info("Shipment status updated [shipmentId={}, orderId={}, status={}]",
                savedShipment.getId(), order.getId(), request.getStatus());
        return ShipmentResponse.fromEntity(savedShipment);
    }
}
