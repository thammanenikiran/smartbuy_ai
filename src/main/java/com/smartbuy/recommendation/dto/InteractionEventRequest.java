package com.smartbuy.recommendation.dto;

import com.smartbuy.entity.UserInteraction;
import jakarta.validation.constraints.NotNull;

public class InteractionEventRequest {

    @NotNull(message = "Product ID is required")
    private Long productId;

    @NotNull(message = "Interaction type is required")
    private UserInteraction.InteractionType interactionType;

    private String context;

    public Long getProductId() {
        return productId;
    }

    public void setProductId(Long productId) {
        this.productId = productId;
    }

    public UserInteraction.InteractionType getInteractionType() {
        return interactionType;
    }

    public void setInteractionType(UserInteraction.InteractionType interactionType) {
        this.interactionType = interactionType;
    }

    public String getContext() {
        return context;
    }

    public void setContext(String context) {
        this.context = context;
    }
}
