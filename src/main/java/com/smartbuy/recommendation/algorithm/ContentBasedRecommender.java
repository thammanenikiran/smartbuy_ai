package com.smartbuy.recommendation.algorithm;

import com.smartbuy.entity.Product;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class ContentBasedRecommender {

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "from", "that", "this", "into", "your", "our", "are", "was", "has", "have"
    );

    private final CosineSimilarity cosineSimilarity;

    public ContentBasedRecommender(CosineSimilarity cosineSimilarity) {
        this.cosineSimilarity = cosineSimilarity;
    }

    public Map<String, Double> extractFeatureVector(Product product) {
        Map<String, Double> vector = new HashMap<>();

        if (product.getCategory() != null) {
            String catKey = "cat:" + product.getCategory().getName().toLowerCase(Locale.ROOT);
            vector.put(catKey, 3.0);
        }

        if (product.getBrand() != null) {
            String brandKey = "brand:" + product.getBrand().getName().toLowerCase(Locale.ROOT);
            vector.put(brandKey, 2.0);
        }

        if (product.getTags() != null) {
            for (String tag : product.getTags().split("[,;\\s]+")) {
                String clean = tag.trim().toLowerCase(Locale.ROOT);
                if (!clean.isBlank() && !STOP_WORDS.contains(clean)) {
                    vector.put("tag:" + clean, 1.5);
                }
            }
        }

        if (product.getPrice() != null) {
            double price = product.getPrice().doubleValue();
            String priceBucket = price < 500 ? "price:budget"
                    : price < 2000 ? "price:mid"
                    : price < 10000 ? "price:premium" : "price:luxury";
            vector.put(priceBucket, 1.0);
        }

        if (product.getAverageRating() >= 4.5) {
            vector.put("rating:top", 0.75);
        } else if (product.getAverageRating() >= 3.8) {
            vector.put("rating:good", 0.4);
        }

        if (product.getName() != null) {
            for (String token : product.getName().toLowerCase(Locale.ROOT).split("\\W+")) {
                if (token.length() > 2 && !STOP_WORDS.contains(token)) {
                    vector.merge("word:" + token, 1.0, Double::sum);
                }
            }
        }

        if (product.getAttributesJson() != null && !product.getAttributesJson().isBlank()) {
            int attrCount = 0;
            for (String token : product.getAttributesJson().toLowerCase(Locale.ROOT).split("[\"{}\\[\\],:\\s]+")) {
                if (token.length() > 2 && !STOP_WORDS.contains(token)) {
                    vector.merge("attr:" + token, 0.75, Double::sum);
                    if (++attrCount >= 16) {
                        break;
                    }
                }
            }
        }

        if (product.getDescription() != null && !product.getDescription().isBlank()) {
            int descCount = 0;
            for (String token : product.getDescription().toLowerCase(Locale.ROOT).split("\\W+")) {
                if (token.length() > 3 && !STOP_WORDS.contains(token)) {
                    vector.merge("desc:" + token, 0.35, Double::sum);
                    if (++descCount >= 15) {
                        break;
                    }
                }
            }
        }

        return vector;
    }

    public double calculateSimilarity(Product a, Product b) {
        Map<String, Double> vecA = extractFeatureVector(a);
        Map<String, Double> vecB = extractFeatureVector(b);
        return cosineSimilarity.calculate(vecA, vecB);
    }
}
