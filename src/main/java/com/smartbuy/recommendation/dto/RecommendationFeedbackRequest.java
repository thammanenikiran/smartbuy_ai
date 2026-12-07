package com.smartbuy.recommendation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class RecommendationFeedbackRequest {

    @NotNull(message = "Product ID is required")
    private Long productId;

    @NotBlank(message = "Recommendation type is required")
    private String recommendationType;

    @NotBlank(message = "Action is required")
    private String action; // IMPRESSION, CLICK, DISMISS, PURCHASE

    public Long getProductId() {
        return productId;
    }

    public void setProductId(Long productId) {
        this.productId = productId;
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
}
