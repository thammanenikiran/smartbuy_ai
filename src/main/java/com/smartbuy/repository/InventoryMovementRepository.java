package com.smartbuy.repository;

import com.smartbuy.entity.InventoryMovement;
import com.smartbuy.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {

    Page<InventoryMovement> findByProductOrderByTimestampDesc(Product product, Pageable pageable);

    List<InventoryMovement> findTop50ByOrderByTimestampDesc();
}
