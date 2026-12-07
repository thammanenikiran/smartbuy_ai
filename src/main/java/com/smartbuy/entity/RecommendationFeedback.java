package com.smartbuy.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "recommendation_feedback", indexes = {
        @Index(name = "idx_rec_feedback_user", columnList = "user_id"),
        @Index(name = "idx_rec_feedback_time", columnList = "timestamp")
})
public class RecommendationFeedback {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false, length = 50)
    private String recommendationType; // PERSONALIZED, SIMILAR, TRENDING, FREQUENTLY_BOUGHT

    @Column(nullable = false, length = 30)
    private String action; // IMPRESSION, CLICK, DISMISS, PURCHASE

    @Column(nullable = false, updatable = false)
    private Instant timestamp;

    public RecommendationFeedback() {
    }

    public RecommendationFeedback(User user, Product product, String recommendationType, String action) {
        this.user = user;
        this.product = product;
        this.recommendationType = recommendationType;
        this.action = action;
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

    public String getRecommendationType() {
        return recommendationType;
    }

    public void setRecommendationType(String recommendationType) {
        this.recommendationType = recommendationType;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public Instant getTimestamp() {
        return timestamp;
    }
}
