package com.smartbuy.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "inventory_movements", indexes = {
        @Index(name = "idx_inv_movements_product", columnList = "product_id"),
        @Index(name = "idx_inv_movements_time", columnList = "timestamp")
})
public class InventoryMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false)
    private int quantityChange; // +10, -2, etc.

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MovementType movementType;

    @Column(length = 100)
    private String referenceId; // order ID, adjustment ID, etc.

    @Column(length = 255)
    private String reason;

    @Column(length = 150)
    private String actorEmail;

    @Column(nullable = false, updatable = false)
    private Instant timestamp;

    public enum MovementType {
        RESTOCK,
        ORDER_RESERVATION,
        ORDER_RELEASE,
        ORDER_FULFILLMENT,
        ADJUSTMENT,
        RETURN_RESTOCK
    }

    public InventoryMovement() {
    }

    public InventoryMovement(
            Product product,
            int quantityChange,
            MovementType movementType,
            String referenceId,
            String reason,
            String actorEmail) {
        this.product = product;
        this.quantityChange = quantityChange;
        this.movementType = movementType;
        this.referenceId = referenceId;
        this.reason = reason;
        this.actorEmail = actorEmail;
        this.timestamp = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public void setProduct(Product product) {
        this.product = product;
    }

    public int getQuantityChange() {
        return quantityChange;
    }

    public void setQuantityChange(int quantityChange) {
        this.quantityChange = quantityChange;
    }

    public MovementType getMovementType() {
        return movementType;
    }

    public void setMovementType(MovementType movementType) {
        this.movementType = movementType;
    }

    public String getReferenceId() {
        return referenceId;
    }

    public void setReferenceId(String referenceId) {
        this.referenceId = referenceId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getActorEmail() {
        return actorEmail;
    }

    public void setActorEmail(String actorEmail) {
        this.actorEmail = actorEmail;
    }

    public Instant getTimestamp() {
        return timestamp;
    }
}
