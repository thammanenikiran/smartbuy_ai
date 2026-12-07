package com.smartbuy.recommendation.algorithm;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
public class CosineSimilarity {

    public double calculate(Map<String, Double> vectorA, Map<String, Double> vectorB) {
        if (vectorA == null || vectorB == null || vectorA.isEmpty() || vectorB.isEmpty()) {
            return 0.0;
        }

        double dotProduct = 0.0;
        for (Map.Entry<String, Double> entry : vectorA.entrySet()) {
            Double valB = vectorB.get(entry.getKey());
            if (valB != null) {
                dotProduct += entry.getValue() * valB;
            }
        }

        double normA = 0.0;
        for (Double val : vectorA.values()) {
            normA += val * val;
        }

        double normB = 0.0;
        for (Double val : vectorB.values()) {
            normB += val * val;
        }

        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }

        return dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
