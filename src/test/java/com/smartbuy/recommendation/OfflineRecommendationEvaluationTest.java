package com.smartbuy.recommendation;

import com.smartbuy.entity.Brand;
import com.smartbuy.entity.Category;
import com.smartbuy.entity.Product;
import com.smartbuy.entity.User;
import com.smartbuy.entity.UserInteraction;
import com.smartbuy.recommendation.algorithm.ContentBasedRecommender;
import com.smartbuy.recommendation.algorithm.CosineSimilarity;
import com.smartbuy.recommendation.algorithm.HybridRecommendationCore;
import com.smartbuy.recommendation.evaluation.OfflineEvaluationMetrics;
import com.smartbuy.recommendation.evaluation.OfflineEvaluationReport;
import com.smartbuy.recommendation.evaluation.OfflineRecommendationEvaluator;
import com.smartbuy.recommendation.scoring.RecommendationScoringConfig;
import com.smartbuy.repository.ProductRepository;
import com.smartbuy.repository.UserInteractionRepository;
import com.smartbuy.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class OfflineRecommendationEvaluationTest {

    private OfflineRecommendationEvaluator evaluator;

    @BeforeEach
    void setUp() {
        CosineSimilarity cosine = new CosineSimilarity();
        ContentBasedRecommender content = new ContentBasedRecommender(cosine);
        RecommendationScoringConfig config = new RecommendationScoringConfig();
        HybridRecommendationCore core = new HybridRecommendationCore(cosine, config);
        evaluator = new OfflineRecommendationEvaluator(
                Mockito.mock(UserInteractionRepository.class),
                Mockito.mock(ProductRepository.class),
                Mockito.mock(UserRepository.class),
                content,
                cosine,
                config,
                core
        );
    }

    @Test
    @DisplayName("Evaluation metrics P@K, R@K, NDCG@K, MRR match analytical values")
    void testMetricFormulas() {
        List<Long> rec = List.of(10L, 20L, 30L, 40L, 50L);
        Set<Long> rel = Set.of(20L, 40L);

        assertEquals(0.4, OfflineRecommendationEvaluator.precisionAtK(rec, rel, 5), 0.0001);
        assertEquals(1.0, OfflineRecommendationEvaluator.recallAtK(rec, rel), 0.0001);
        assertEquals(0.5, OfflineRecommendationEvaluator.mrr(rec, rel), 0.0001);

        // Ranks 2 and 4 relevant -> DCG = 1/log2(3) + 1/log2(5), IDCG = 1/log2(2) + 1/log2(3)
        double expectedDcg = (1.0 / (Math.log(3) / Math.log(2))) + (1.0 / (Math.log(5) / Math.log(2)));
        double expectedIdcg = 1.0 + (1.0 / (Math.log(3) / Math.log(2)));
        assertEquals(expectedDcg / expectedIdcg, OfflineRecommendationEvaluator.ndcgAtK(rec, rel, 5), 0.0001);
    }

    @Test
    @DisplayName("Sparse datasets honestly report insufficientData = true without fabricated accuracy")
    void testInsufficientDataHonesty() {
        OfflineEvaluationReport report = evaluator.evaluateDataset(
                "REAL_DATABASE",
                3L,
                5L,
                List.of(),
                List.of(),
                5
        );
        assertFalse(report.sufficientData());
        assertTrue(report.results().isEmpty());
        assertTrue(report.message().contains("Insufficient"));
    }

    @Test
    @DisplayName("Synthetic correctness benchmark compares Popularity, Content, CF, and Hybrid using chronological split")
    void testSyntheticAlgorithmComparisonBenchmark() {
        Category audio = new Category("Audio", "audio", "Audio gear", null);
        audio.setId(1L);
        Category compute = new Category("Computing", "computing", "Laptops", null);
        compute.setId(2L);
        Category wearables = new Category("Wearables", "wearables", "Watches", null);
        wearables.setId(3L);

        Brand sound = new Brand("SoundWave", "soundwave", "Audio", null);
        Brand techPro = new Brand("TechPro", "techpro", "Compute", null);
        Brand fitPulse = new Brand("FitPulse", "fitpulse", "Wearables", null);

        List<Product> catalog = new ArrayList<>();
        for (int i = 1; i <= 21; i++) {
            Category cat = i <= 7 ? audio : (i <= 14 ? compute : wearables);
            Brand br = i <= 7 ? sound : (i <= 14 ? techPro : fitPulse);
            String tags = i <= 7 ? "audio,anc,wireless" : (i <= 14 ? "laptop,ultrabook,ssd" : "fitness,watch,amoled");
            Product p = new Product();
            p.setId((long) i);
            p.setSku("BENCH-" + i);
            p.setName(cat.getName() + " Model " + i);
            p.setCategory(cat);
            p.setBrand(br);
            p.setTags(tags);
            p.setPrice(BigDecimal.valueOf(2000L + (i * 250L)));
            p.setStockQuantity(20);
            p.setReviewCount((i % 7) * 10 + 5);
            p.setAverageRating(4.0 + ((i % 5) * 0.2));
            p.setActive(true);
            p.setArchived(false);
            catalog.add(p);
        }

        // 12 synthetic users across 3 interest clusters interacting chronologically
        List<UserInteraction> interactions = new ArrayList<>();
        Instant base = Instant.now().minus(30, ChronoUnit.DAYS);
        int tsOffset = 0;
        for (int u = 1; u <= 12; u++) {
            User user = new User();
            ReflectionTestUtils.setField(user, "id", (long) u);
            user.setEmail("bench-u" + u + "@synthetic.local");

            int clusterStart = ((u - 1) % 3) * 7; // 0 (Audio), 7 (Compute), 14 (Wearables)
            for (int offset = 0; offset < 6; offset++) {
                Product item = catalog.get(clusterStart + offset);
                UserInteraction.InteractionType type = offset >= 4
                        ? UserInteraction.InteractionType.PURCHASE
                        : UserInteraction.InteractionType.VIEW;
                UserInteraction ui = new UserInteraction(user, item, type, "synthetic_benchmark");
                ReflectionTestUtils.setField(ui, "timestamp", base.plus(tsOffset++, ChronoUnit.HOURS));
                interactions.add(ui);
            }
        }

        OfflineEvaluationReport report = evaluator.evaluateDataset(
                "SYNTHETIC_CORRECTNESS_BENCHMARK",
                12L,
                interactions.size(),
                catalog,
                interactions,
                5
        );

        assertTrue(report.sufficientData());
        assertEquals(12, report.evaluatedUsersCount());
        assertEquals(4, report.results().size());
        assertNotNull(report.tunedWeights());

        System.out.println("=== SYNTHETIC BENCHMARK (CHRONOLOGICAL SPLIT, NOT REAL USER DATA) ===");
        System.out.println("Tuned Validation Weights: " + report.tunedWeights());
        for (OfflineEvaluationMetrics m : report.results()) {
            System.out.printf("%s | P@5=%.4f P@10=%.4f R@5=%.4f R@10=%.4f F1@10=%.4f NDCG@5=%.4f NDCG@10=%.4f Hit@10=%.4f MRR=%.4f Cov=%.4f Div=%.4f Lat=%.4fms%n",
                    m.algorithmName(), m.precisionAt5(), m.precisionAt10(), m.recallAt5(), m.recallAt10(),
                    m.f1At10(), m.ndcgAt5(), m.ndcgAt10(), m.hitRateAt10(), m.mrr(),
                    m.catalogCoverage(), m.diversity(), m.meanLatencyMs());
        }

        OfflineEvaluationMetrics pop = report.results().stream().filter(r -> "POPULARITY".equals(r.algorithmName())).findFirst().orElseThrow();
        OfflineEvaluationMetrics hybrid = report.results().stream().filter(r -> "HYBRID".equals(r.algorithmName())).findFirst().orElseThrow();
        assertTrue(hybrid.ndcgAt10() >= pop.ndcgAt10(), "Hybrid should match or beat pure popularity on clustered history");
        assertTrue(hybrid.hitRateAt10() > 0.0);
    }
}
