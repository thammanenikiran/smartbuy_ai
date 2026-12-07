package com.smartbuy.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "order_status_history", indexes = {
        @Index(name = "idx_status_hist_order", columnList = "order_id")
})
public class OrderStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Order.OrderStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Order.OrderStatus toStatus;

    @Column(length = 500)
    private String comment;

    @Column(length = 150)
    private String actorEmail;

    @Column(nullable = false, updatable = false)
    private Instant timestamp;

    public OrderStatusHistory() {
    }

    public OrderStatusHistory(
            Order order,
            Order.OrderStatus fromStatus,
            Order.OrderStatus toStatus,
            String comment,
            String actorEmail) {
        this.order = order;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.comment = comment;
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

    public Order getOrder() {
        return order;
    }

    public void setOrder(Order order) {
        this.order = order;
    }

    public Order.OrderStatus getFromStatus() {
        return fromStatus;
    }

    public void setFromStatus(Order.OrderStatus fromStatus) {
        this.fromStatus = fromStatus;
    }

    public Order.OrderStatus getToStatus() {
        return toStatus;
    }

    public void setToStatus(Order.OrderStatus toStatus) {
        this.toStatus = toStatus;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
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
