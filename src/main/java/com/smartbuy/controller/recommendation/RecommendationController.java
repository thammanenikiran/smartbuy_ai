package com.smartbuy.controller.recommendation;

import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.recommendation.dto.InteractionEventRequest;
import com.smartbuy.recommendation.dto.RecommendationFeedbackRequest;
import com.smartbuy.recommendation.dto.RecommendationMetricsResponse;
import com.smartbuy.recommendation.dto.RecommendationResponse;
import com.smartbuy.recommendation.service.RecommendationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/recommendations")
@Tag(name = "AI Recommendations", description = "Hybrid AI Recommendation Engine APIs")
public class RecommendationController {

    private final RecommendationService recommendationService;

    public RecommendationController(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    @GetMapping("/personalized")
    @Operation(summary = "Get personalized hybrid recommendations for current customer")
    public ResponseEntity<ApiResponse<List<RecommendationResponse>>> getPersonalizedRecommendations(
            Authentication authentication,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(ApiResponse.ok(
                recommendationService.getPersonalizedRecommendations(authentication.getName(), limit)
        ));
    }

    @GetMapping("/similar/{productId}")
    @Operation(summary = "Get content-based similar products")
    public ResponseEntity<ApiResponse<List<RecommendationResponse>>> getSimilarProducts(
            @PathVariable Long productId,
            @RequestParam(defaultValue = "6") int limit) {
        return ResponseEntity.ok(ApiResponse.ok(
                recommendationService.getSimilarProducts(productId, limit)
        ));
    }

    @GetMapping("/trending")
    @Operation(summary = "Get trending popularity recommendations (Public)")
    public ResponseEntity<ApiResponse<List<RecommendationResponse>>> getTrendingRecommendations(
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(ApiResponse.ok(
                recommendationService.getTrendingRecommendations(limit)
        ));
    }

    @GetMapping("/frequently-bought-together/{productId}")
    @Operation(summary = "Get frequently purchased together products")
    public ResponseEntity<ApiResponse<List<RecommendationResponse>>> getFrequentlyBoughtTogether(
            @PathVariable Long productId,
            @RequestParam(defaultValue = "4") int limit) {
        return ResponseEntity.ok(ApiResponse.ok(
                recommendationService.getFrequentlyBoughtTogether(productId, limit)
        ));
    }

    @PostMapping("/feedback")
    @Operation(summary = "Record recommendation feedback (Impression, Click, Dismiss, Purchase)")
    public ResponseEntity<ApiResponse<Void>> recordFeedback(
            Authentication authentication,
            @Valid @RequestBody RecommendationFeedbackRequest request) {
        recommendationService.recordFeedback(authentication.getName(), request);
        return ResponseEntity.ok(ApiResponse.ok("Recommendation feedback recorded", null));
    }
}
