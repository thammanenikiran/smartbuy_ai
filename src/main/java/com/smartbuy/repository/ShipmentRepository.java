package com.smartbuy.repository;

import com.smartbuy.entity.Order;
import com.smartbuy.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;

@Repository
public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    Optional<Shipment> findByOrder(Order order);

    Optional<Shipment> findByTrackingNumber(String trackingNumber);

    long countByStatus(Shipment.ShipmentStatus status);

    long countByStatusIn(Collection<Shipment.ShipmentStatus> statuses);
}
