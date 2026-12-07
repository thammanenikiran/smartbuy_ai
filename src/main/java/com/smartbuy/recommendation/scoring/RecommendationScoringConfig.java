package com.smartbuy.recommendation.scoring;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RecommendationScoringConfig {

    @Value("${app.recommendation.weight.content:0.40}")
    private double contentWeight = 0.40;

    @Value("${app.recommendation.weight.collaborative:0.35}")
    private double collaborativeWeight = 0.35;

    @Value("${app.recommendation.weight.popularity:0.15}")
    private double popularityWeight = 0.15;

    @Value("${app.recommendation.weight.recency:0.10}")
    private double recencyWeight = 0.10;

    public double getContentWeight() {
        return contentWeight;
    }

    public double getCollaborativeWeight() {
        return collaborativeWeight;
    }

    public double getPopularityWeight() {
        return popularityWeight;
    }

    public double getRecencyWeight() {
        return recencyWeight;
    }

    public double computeScore(
            double contentSimilarity,
            double collaborativeSimilarity,
            double popularityScore,
            double recencyScore) {

        return (contentWeight * contentSimilarity)
                + (collaborativeWeight * collaborativeSimilarity)
                + (popularityWeight * popularityScore)
                + (recencyWeight * recencyScore);
    }
}
