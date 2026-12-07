package com.smartbuy.recommendation;

import com.smartbuy.recommendation.algorithm.CosineSimilarity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CosineSimilarityTest {

    private final CosineSimilarity cosineSimilarity = new CosineSimilarity();

    @Test
    @DisplayName("Identical vectors have cosine similarity of 1.0")
    void testIdenticalVectors() {
        Map<String, Double> vecA = Map.of("apple", 1.0, "banana", 2.0);
        Map<String, Double> vecB = Map.of("apple", 1.0, "banana", 2.0);

        double similarity = cosineSimilarity.calculate(vecA, vecB);
        assertEquals(1.0, similarity, 0.0001);
    }

    @Test
    @DisplayName("Orthogonal vectors have cosine similarity of 0.0")
    void testOrthogonalVectors() {
        Map<String, Double> vecA = Map.of("cat:electronics", 3.0);
        Map<String, Double> vecB = Map.of("cat:clothing", 3.0);

        double similarity = cosineSimilarity.calculate(vecA, vecB);
        assertEquals(0.0, similarity, 0.0001);
    }

    @Test
    @DisplayName("Partially overlapping vectors compute positive cosine similarity")
    void testPartiallyOverlappingVectors() {
        Map<String, Double> vecA = Map.of("cat:electronics", 3.0, "brand:sony", 2.0);
        Map<String, Double> vecB = Map.of("cat:electronics", 3.0, "brand:samsung", 2.0);

        double similarity = cosineSimilarity.calculate(vecA, vecB);
        assertTrue(similarity > 0.0 && similarity < 1.0);
    }
}
