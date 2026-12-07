package com.smartbuy.recommendation.service;

import com.smartbuy.recommendation.dto.InteractionEventRequest;
import com.smartbuy.recommendation.dto.RecommendationFeedbackRequest;
import com.smartbuy.recommendation.dto.RecommendationMetricsResponse;
import com.smartbuy.recommendation.dto.RecommendationResponse;

import java.util.List;

public interface RecommendationService {

    List<RecommendationResponse> getPersonalizedRecommendations(String userEmail, int limit);

    List<RecommendationResponse> getSimilarProducts(Long productId, int limit);

    List<RecommendationResponse> getTrendingRecommendations(int limit);

    List<RecommendationResponse> getFrequentlyBoughtTogether(Long productId, int limit);

    void recordInteraction(String userEmail, InteractionEventRequest request);

    void recordFeedback(String userEmail, RecommendationFeedbackRequest request);

    RecommendationMetricsResponse getEvaluationMetrics();
}
