package com.smartbuy.recommendation.algorithm;

import com.smartbuy.entity.Product;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Component
public class ContentBasedRecommender {

    private final CosineSimilarity cosineSimilarity;

    public ContentBasedRecommender(CosineSimilarity cosineSimilarity) {
        this.cosineSimilarity = cosineSimilarity;
    }

    public Map<String, Double> extractFeatureVector(Product product) {
        Map<String, Double> vector = new HashMap<>();

        if (product.getCategory() != null) {
            // Category has strong weight
            String catKey = "cat:" + product.getCategory().getName().toLowerCase(Locale.ROOT);
            vector.put(catKey, 3.0);
        }

        if (product.getBrand() != null) {
            // Brand feature
            String brandKey = "brand:" + product.getBrand().getName().toLowerCase(Locale.ROOT);
            vector.put(brandKey, 2.0);
        }

        if (product.getTags() != null) {
            for (String tag : product.getTags().split("[,;\\s]+")) {
                if (!tag.isBlank()) {
                    vector.put("tag:" + tag.trim().toLowerCase(Locale.ROOT), 1.5);
                }
            }
        }

        // Price bucket feature (e.g. Under 500, 500-2000, 2000-10000, 10000+)
        if (product.getPrice() != null) {
            double price = product.getPrice().doubleValue();
            String priceBucket = price < 500 ? "price:budget"
                    : price < 2000 ? "price:mid"
                    : price < 10000 ? "price:premium" : "price:luxury";
            vector.put(priceBucket, 1.0);
        }

        // Name tokens
        if (product.getName() != null) {
            for (String token : product.getName().toLowerCase(Locale.ROOT).split("\\W+")) {
                if (token.length() > 2) {
                    vector.merge("word:" + token, 1.0, Double::sum);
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
