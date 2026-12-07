package com.smartbuy.controller.recommendation;

import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.recommendation.dto.InteractionEventRequest;
import com.smartbuy.recommendation.service.RecommendationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/interactions")
@Tag(name = "Customer Interactions", description = "Customer behavior and interaction event collection")
public class InteractionController {

    private final RecommendationService recommendationService;

    public InteractionController(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    @PostMapping
    @Operation(summary = "Record user interaction event (View, Wishlist, Cart, Purchase, Search)")
    public ResponseEntity<ApiResponse<Void>> recordInteraction(
            Authentication authentication,
            @Valid @RequestBody InteractionEventRequest request) {
        recommendationService.recordInteraction(authentication.getName(), request);
        return ResponseEntity.ok(ApiResponse.ok("Interaction recorded successfully", null));
    }
}
