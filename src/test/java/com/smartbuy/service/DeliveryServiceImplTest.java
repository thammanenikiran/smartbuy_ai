package com.smartbuy.service;

import com.smartbuy.dto.request.ShipmentStatusUpdateRequest;
import com.smartbuy.dto.response.ShipmentResponse;
import com.smartbuy.entity.*;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.*;
import com.smartbuy.service.impl.DeliveryServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceImplTest {

    @Mock
    private ShipmentRepository shipmentRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private InventoryMovementRepository inventoryMovementRepository;

    private DeliveryService deliveryService;
    private User owner;
    private User intruder;
    private User admin;
    private Order order;
    private Shipment shipment;

    @BeforeEach
    void setUp() {
        deliveryService = new DeliveryServiceImpl(
                shipmentRepository,
                orderRepository,
                userRepository,
                paymentRepository,
                productRepository,
                inventoryMovementRepository
        );

        owner = new User();
        ReflectionTestUtils.setField(owner, "id", 1L);
        owner.setEmail("owner@smartbuy.ai");
        owner.setRole(Role.CUSTOMER);
        owner.setActive(true);

        intruder = new User();
        ReflectionTestUtils.setField(intruder, "id", 2L);
        intruder.setEmail("intruder@smartbuy.ai");
        intruder.setRole(Role.CUSTOMER);
        intruder.setActive(true);

        admin = new User();
        ReflectionTestUtils.setField(admin, "id", 3L);
        admin.setEmail("admin@smartbuy.ai");
        admin.setRole(Role.ADMIN);
        admin.setActive(true);

        order = new Order();
        ReflectionTestUtils.setField(order, "id", 10L);
        order.setOrderNumber("ORD-10");
        order.setUser(owner);
        order.setStatus(Order.OrderStatus.PROCESSING);
        order.setPaymentMethod("COD");
        order.setPaymentStatus(Order.PaymentStatus.PENDING);

        shipment = new Shipment();
        ReflectionTestUtils.setField(shipment, "id", 100L);
        shipment.setOrder(order);
        shipment.setTrackingNumber("SBX-100");
        shipment.setStatus(Shipment.ShipmentStatus.LABEL_CREATED);
    }

    @Test
    @DisplayName("Customer cannot view another customer's shipment by ID")
    void testGetShipmentByIdRejectsNonOwner() {
        when(userRepository.findByEmail("intruder@smartbuy.ai")).thenReturn(Optional.of(intruder));
        when(shipmentRepository.findById(100L)).thenReturn(Optional.of(shipment));

        assertThrows(ResourceNotFoundException.class,
                () -> deliveryService.getShipmentById("intruder@smartbuy.ai", 100L));
    }

    @Test
    @DisplayName("Admin can view any shipment by ID")
    void testGetShipmentByIdAllowsAdmin() {
        when(userRepository.findByEmail("admin@smartbuy.ai")).thenReturn(Optional.of(admin));
        when(shipmentRepository.findById(100L)).thenReturn(Optional.of(shipment));

        ShipmentResponse resp = deliveryService.getShipmentById("admin@smartbuy.ai", 100L);

        assertNotNull(resp);
        assertEquals("SBX-100", resp.trackingNumber());
    }

    @Test
    @DisplayName("Delivering COD shipment deducts reserved stock and marks Payment PAID")
    void testDeliverCodShipmentSyncsStockAndPayment() {
        Product product = new Product();
        ReflectionTestUtils.setField(product, "id", 5L);
        product.setStockQuantity(10);
        product.setReservedStock(2);

        OrderItem item = new OrderItem(order, product, "SKU5", "Item 5",
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("100.00"), 2, new BigDecimal("200.00"));
        order.getItems().add(item);

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setStatus(Order.PaymentStatus.PENDING);

        when(shipmentRepository.findById(100L)).thenReturn(Optional.of(shipment));
        when(paymentRepository.findByOrder(order)).thenReturn(Optional.of(payment));
        when(shipmentRepository.save(any(Shipment.class))).thenAnswer(i -> i.getArgument(0));

        ShipmentStatusUpdateRequest req = new ShipmentStatusUpdateRequest();
        req.setStatus(Shipment.ShipmentStatus.DELIVERED);
        req.setLocation("Bengaluru Hub");
        req.setDescription("Delivered");

        ShipmentResponse resp = deliveryService.updateShipmentStatus(100L, req, "admin@smartbuy.ai");

        assertEquals("DELIVERED", resp.status());
        assertEquals(8, product.getStockQuantity());
        assertEquals(0, product.getReservedStock());
        assertEquals(Order.PaymentStatus.PAID, order.getPaymentStatus());
        assertEquals(Order.PaymentStatus.PAID, payment.getStatus());
        verify(inventoryMovementRepository).save(any(InventoryMovement.class));
    }
}
