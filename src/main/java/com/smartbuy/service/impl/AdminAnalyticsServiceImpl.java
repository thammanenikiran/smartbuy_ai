package com.smartbuy.service.impl;

import com.smartbuy.dto.response.*;
import com.smartbuy.entity.Order;
import com.smartbuy.entity.Shipment;
import com.smartbuy.repository.*;
import com.smartbuy.service.AdminAnalyticsService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class AdminAnalyticsServiceImpl implements AdminAnalyticsService {

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final ComplaintRepository complaintRepository;
    private final RefundRepository refundRepository;
    private final ShipmentRepository shipmentRepository;
    private final ReturnRequestRepository returnRequestRepository;
    private final AuditLogRepository auditLogRepository;

    public AdminAnalyticsServiceImpl(
            OrderRepository orderRepository,
            UserRepository userRepository,
            ProductRepository productRepository,
            ComplaintRepository complaintRepository,
            RefundRepository refundRepository,
            ShipmentRepository shipmentRepository,
            ReturnRequestRepository returnRequestRepository,
            AuditLogRepository auditLogRepository) {
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.productRepository = productRepository;
        this.complaintRepository = complaintRepository;
        this.refundRepository = refundRepository;
        this.shipmentRepository = shipmentRepository;
        this.returnRequestRepository = returnRequestRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardSummaryResponse getDashboardSummary() {
        BigDecimal totalRevenue = orderRepository.calculateTotalRevenue();
        long totalOrders = orderRepository.count();
        long totalCustomers = userRepository.count();
        long totalProducts = productRepository.count();
        long lowStockCount = productRepository.findLowStockProducts(10, PageRequest.of(0, 100)).size();
        long pendingOrders = orderRepository.countByStatus(Order.OrderStatus.PENDING_PAYMENT)
                + orderRepository.countByStatus(Order.OrderStatus.CONFIRMED);
        long openComplaints = complaintRepository.countOpenComplaints();

        return new DashboardSummaryResponse(
                totalRevenue != null ? totalRevenue : BigDecimal.ZERO,
                totalOrders,
                totalCustomers,
                totalProducts,
                lowStockCount,
                pendingOrders,
                openComplaints
        );
    }

    @Override
    @Transactional(readOnly = true)
    public SalesAnalyticsResponse getSalesAnalytics() {
        BigDecimal totalRevenue = orderRepository.calculateTotalRevenue();
        if (totalRevenue == null) totalRevenue = BigDecimal.ZERO;

        long totalOrders = orderRepository.count();
        BigDecimal avgOrderValue = totalOrders > 0
                ? totalRevenue.divide(BigDecimal.valueOf(totalOrders), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        BigDecimal totalRefunds = refundRepository.calculateTotalRefundAmount();
        if (totalRefunds == null) totalRefunds = BigDecimal.ZERO;

        BigDecimal netRevenue = totalRevenue.subtract(totalRefunds).max(BigDecimal.ZERO);

        return new SalesAnalyticsResponse(
                totalRevenue,
                totalOrders,
                avgOrderValue,
                totalRefunds,
                netRevenue
        );
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerAnalyticsResponse getCustomerAnalytics() {
        long total = userRepository.count();
        long active = userRepository.countByActiveTrue();
        long inactive = total - active;

        return new CustomerAnalyticsResponse(total, active, inactive);
    }

    @Override
    @Transactional(readOnly = true)
    public DeliveryAnalyticsResponse getDeliveryAnalytics() {
        long totalShipments = shipmentRepository.count();
        long delivered = shipmentRepository.countByStatus(Shipment.ShipmentStatus.DELIVERED);
        long inTransit = shipmentRepository.countByStatusIn(java.util.List.of(
                Shipment.ShipmentStatus.IN_TRANSIT,
                Shipment.ShipmentStatus.PICKED_UP,
                Shipment.ShipmentStatus.OUT_FOR_DELIVERY
        ));
        long failed = shipmentRepository.countByStatus(Shipment.ShipmentStatus.DELIVERY_FAILED);
        long returns = returnRequestRepository.count();

        return new DeliveryAnalyticsResponse(
                totalShipments,
                delivered,
                inTransit,
                failed,
                returns
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAuditLogs(Pageable pageable) {
        return auditLogRepository.findAllByOrderByTimestampDesc(pageable)
                .map(AuditLogResponse::fromEntity);
    }
}
