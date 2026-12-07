package com.smartbuy.service;

import com.smartbuy.dto.request.ShipmentCreateRequest;
import com.smartbuy.dto.request.ShipmentStatusUpdateRequest;
import com.smartbuy.dto.response.ShipmentResponse;

public interface DeliveryService {

    ShipmentResponse createShipment(ShipmentCreateRequest request, String adminEmail);

    ShipmentResponse getShipmentByOrderId(String userEmail, Long orderId);

    ShipmentResponse getShipmentById(String userEmail, Long id);

    ShipmentResponse updateShipmentStatus(Long shipmentId, ShipmentStatusUpdateRequest request, String actorEmail);
}
