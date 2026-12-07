package com.smartbuy.recommendation.scoring;

import com.smartbuy.entity.UserInteraction;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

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

    @Value("${app.recommendation.cf.user-weight:0.50}")
    private double userBasedCfWeight = 0.50;

    @Value("${app.recommendation.cf.item-weight:0.50}")
    private double itemBasedCfWeight = 0.50;

    @Value("${app.recommendation.diversity.penalty:0.15}")
    private double diversityPenalty = 0.15;

    @Value("${app.recommendation.interaction.recency-decay-lambda:0.02}")
    private double interactionRecencyDecayLambda = 0.02;

    @Value("${app.recommendation.interaction.dedup-window-seconds:60}")
    private long interactionDedupWindowSeconds = 60L;

    @Value("${app.recommendation.interaction.weight.view:1.0}")
    private double weightView = 1.0;

    @Value("${app.recommendation.interaction.weight.search:1.5}")
    private double weightSearch = 1.5;

    @Value("${app.recommendation.interaction.weight.rec-impression:0.1}")
    private double weightRecImpression = 0.1;

    @Value("${app.recommendation.interaction.weight.rec-click:2.0}")
    private double weightRecClick = 2.0;

    @Value("${app.recommendation.interaction.weight.wishlist:3.0}")
    private double weightWishlist = 3.0;

    @Value("${app.recommendation.interaction.weight.review:3.0}")
    private double weightReview = 3.0;

    @Value("${app.recommendation.interaction.weight.cart:4.0}")
    private double weightCart = 4.0;

    @Value("${app.recommendation.interaction.weight.purchase:5.0}")
    private double weightPurchase = 5.0;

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

    public double getUserBasedCfWeight() {
        return userBasedCfWeight;
    }

    public double getItemBasedCfWeight() {
        return itemBasedCfWeight;
    }

    public double getDiversityPenalty() {
        return diversityPenalty;
    }

    public double getInteractionRecencyDecayLambda() {
        return interactionRecencyDecayLambda;
    }

    public long getInteractionDedupWindowSeconds() {
        return interactionDedupWindowSeconds;
    }

    public Map<UserInteraction.InteractionType, Double> getInteractionWeightMap() {
        EnumMap<UserInteraction.InteractionType, Double> map = new EnumMap<>(UserInteraction.InteractionType.class);
        map.put(UserInteraction.InteractionType.VIEW, weightView);
        map.put(UserInteraction.InteractionType.SEARCH, weightSearch);
        map.put(UserInteraction.InteractionType.REC_IMPRESSION, weightRecImpression);
        map.put(UserInteraction.InteractionType.REC_CLICK, weightRecClick);
        map.put(UserInteraction.InteractionType.WISHLIST, weightWishlist);
        map.put(UserInteraction.InteractionType.REVIEW, weightReview);
        map.put(UserInteraction.InteractionType.CART, weightCart);
        map.put(UserInteraction.InteractionType.PURCHASE, weightPurchase);
        return map;
    }

    public double weightFor(UserInteraction.InteractionType type) {
        if (type == null) {
            return 1.0;
        }
        return switch (type) {
            case VIEW -> weightView;
            case SEARCH -> weightSearch;
            case REC_IMPRESSION -> weightRecImpression;
            case REC_CLICK -> weightRecClick;
            case WISHLIST -> weightWishlist;
            case REVIEW -> weightReview;
            case CART -> weightCart;
            case PURCHASE -> weightPurchase;
        };
    }

    public double recencyAdjustedWeight(double baseWeight, Instant interactionTime, Instant now) {
        if (interactionTime == null || now == null) {
            return baseWeight;
        }
        double ageDays = Math.max(0.0, Duration.between(interactionTime, now).toMinutes() / 1440.0);
        return baseWeight * Math.exp(-interactionRecencyDecayLambda * ageDays);
    }

    public double computeScore(
            double contentSimilarity,
            double collaborativeSimilarity,
            double popularityScore,
            double recencyScore) {

        return computeScoreWithWeights(
                contentWeight,
                collaborativeWeight,
                popularityWeight,
                recencyWeight,
                contentSimilarity,
                collaborativeSimilarity,
                popularityScore,
                recencyScore
        );
    }

    public double computeScoreWithWeights(
            double wContent,
            double wCollab,
            double wPop,
            double wRecency,
            double contentSimilarity,
            double collaborativeSimilarity,
            double popularityScore,
            double recencyScore) {

        return (wContent * contentSimilarity)
                + (wCollab * collaborativeSimilarity)
                + (wPop * popularityScore)
                + (wRecency * recencyScore);
    }
}
