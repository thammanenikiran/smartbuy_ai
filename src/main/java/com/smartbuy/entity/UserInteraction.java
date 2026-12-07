package com.smartbuy.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "user_interactions", indexes = {
        @Index(name = "idx_interactions_user_prod", columnList = "user_id, product_id"),
        @Index(name = "idx_interactions_time", columnList = "timestamp"),
        @Index(name = "idx_interactions_type", columnList = "interactionType")
})
public class UserInteraction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private InteractionType interactionType;

    @Column(nullable = false)
    private double weight = 1.0;

    @Column(length = 255)
    private String context;

    @Column(nullable = false, updatable = false)
    private Instant timestamp;

    public enum InteractionType {
        VIEW(1.0),
        SEARCH(1.5),
        REC_IMPRESSION(0.1),
        REC_CLICK(2.0),
        WISHLIST(3.0),
        REVIEW(3.0),
        CART(4.0),
        PURCHASE(5.0);

        private final double defaultWeight;

        InteractionType(double defaultWeight) {
            this.defaultWeight = defaultWeight;
        }

        public double getDefaultWeight() {
            return defaultWeight;
        }
    }

    public UserInteraction() {
    }

    public UserInteraction(User user, Product product, InteractionType interactionType, String context) {
        this.user = user;
        this.product = product;
        this.interactionType = interactionType;
        this.weight = interactionType.getDefaultWeight();
        this.context = context;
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

    public InteractionType getInteractionType() {
        return interactionType;
    }

    public void setInteractionType(InteractionType interactionType) {
        this.interactionType = interactionType;
        this.weight = interactionType.getDefaultWeight();
    }

    public double getWeight() {
        return weight;
    }

    public void setWeight(double weight) {
        this.weight = weight;
    }

    public String getContext() {
        return context;
    }

    public void setContext(String context) {
        this.context = context;
    }

    public Instant getTimestamp() {
        return timestamp;
    }
}
