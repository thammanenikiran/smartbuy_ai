package com.smartbuy.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "browsing_history", indexes = {
        @Index(name = "idx_browsing_history_user", columnList = "user_id"),
        @Index(name = "idx_browsing_history_product", columnList = "product_id"),
        @Index(name = "idx_browsing_history_time", columnList = "viewedAt")
})
public class BrowsingHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false, updatable = false)
    private Instant viewedAt;

    public BrowsingHistory() {
    }

    public BrowsingHistory(User user, Product product) {
        this.user = user;
        this.product = product;
        this.viewedAt = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (viewedAt == null) {
            viewedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Product getProduct() {
        return product;
    }

    public void setProduct(Product product) {
        this.product = product;
    }

    public Instant getViewedAt() {
        return viewedAt;
    }
}
