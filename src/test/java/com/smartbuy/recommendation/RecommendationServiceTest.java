package com.smartbuy.recommendation;

import com.smartbuy.entity.Category;
import com.smartbuy.entity.Product;
import com.smartbuy.entity.User;
import com.smartbuy.entity.UserInteraction;
import com.smartbuy.recommendation.algorithm.ContentBasedRecommender;
import com.smartbuy.recommendation.algorithm.CosineSimilarity;
import com.smartbuy.recommendation.dto.RecommendationResponse;
import com.smartbuy.recommendation.scoring.RecommendationScoringConfig;
import com.smartbuy.recommendation.service.RecommendationService;
import com.smartbuy.recommendation.service.impl.RecommendationServiceImpl;
import com.smartbuy.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RecommendationServiceTest {

    @Mock
    private UserInteractionRepository interactionRepository;

    @Mock
    private RecommendationFeedbackRepository feedbackRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CustomerPreferenceRepository preferenceRepository;

    private RecommendationService recommendationService;
    private User testUser;
    private Product p1;
    private Product p2;
    private Category testCat;

    @BeforeEach
    void setUp() {
        CosineSimilarity cosineSimilarity = new CosineSimilarity();
        ContentBasedRecommender contentRecommender = new ContentBasedRecommender(cosineSimilarity);
        RecommendationScoringConfig scoringConfig = new RecommendationScoringConfig();

        recommendationService = new RecommendationServiceImpl(
                interactionRepository,
                feedbackRepository,
                productRepository,
                userRepository,
                preferenceRepository,
                contentRecommender,
                cosineSimilarity,
                scoringConfig
        );

        testUser = new User();
        testUser.setEmail("rec-user@smartbuy.ai");
        testUser.setActive(true);

        testCat = new Category("Electronics", "electronics", "Tech items", null);
        testCat.setId(1L);

        p1 = new Product();
        p1.setId(1L);
        p1.setSku("P1");
        p1.setName("Wireless Noise-Canceling Headphones");
        p1.setCategory(testCat);
        p1.setPrice(new BigDecimal("9999.00"));
        p1.setStockQuantity(10);
        p1.setActive(true);
        p1.setArchived(false);

        p2 = new Product();
        p2.setId(2L);
        p2.setSku("P2");
        p2.setName("Wireless Earbuds Bluetooth");
        p2.setCategory(testCat);
        p2.setPrice(new BigDecimal("4999.00"));
        p2.setStockQuantity(10);
        p2.setActive(true);
        p2.setArchived(false);
    }

    @Test
    @DisplayName("Similar products returns products with high content similarity")
    void testSimilarProducts() {
        when(productRepository.findByIdAndArchivedFalse(1L)).thenReturn(Optional.of(p1));
        when(productRepository.findAvailableCatalogProducts()).thenReturn(List.of(p1, p2));

        List<RecommendationResponse> similar = recommendationService.getSimilarProducts(1L, 5);

        assertNotNull(similar);
        assertFalse(similar.isEmpty());
        assertEquals("P2", similar.get(0).sku());
        assertTrue(similar.get(0).score() > 0.0);
    }

    @Test
    @DisplayName("Cold start user without preferences gets trending recommendations")
    void testColdStartTrendingFallback() {
        when(userRepository.findByEmail("rec-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(interactionRepository.findUserProductWeights(testUser)).thenReturn(List.of());
        when(preferenceRepository.findByUser(testUser)).thenReturn(Optional.empty());
        when(productRepository.findTrendingProducts(any())).thenReturn(List.of(p1, p2));

        List<RecommendationResponse> recs = recommendationService.getPersonalizedRecommendations("rec-user@smartbuy.ai", 5);

        assertNotNull(recs);
        assertEquals(2, recs.size());
        assertTrue(recs.get(0).explanation().contains("Trending"));
    }

    @Test
    @DisplayName("Personalized recommendations handle interacted user and null createdAt safely")
    void testPersonalizedRecommendationsWithInteractions() {
        when(userRepository.findByEmail("rec-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(interactionRepository.findUserProductWeights(testUser))
                .thenReturn(List.<Object[]>of(new Object[]{1L, 5.0}));
        when(productRepository.findAllWithDetailsByIdIn(anyCollection())).thenReturn(List.of(p1));
        when(interactionRepository.findCollaborativeCandidatesForProducts(anyList(), any()))
                .thenReturn(List.of());
        when(productRepository.findAvailableCatalogProducts()).thenReturn(List.of(p1, p2));

        List<RecommendationResponse> recs = recommendationService.getPersonalizedRecommendations("rec-user@smartbuy.ai", 5);

        assertNotNull(recs);
        assertEquals(1, recs.size());
        assertEquals("P2", recs.get(0).sku());
        assertTrue(recs.get(0).score() > 0.0);
    }

    @Test
    @DisplayName("Out-of-stock products are excluded from similar and personalized recommendations")
    void testOutOfStockProductsExcluded() {
        Product outOfStock = new Product();
        outOfStock.setId(3L);
        outOfStock.setSku("P3-OOS");
        outOfStock.setName("Wireless Studio Headphones");
        outOfStock.setCategory(testCat);
        outOfStock.setPrice(new BigDecimal("8999.00"));
        outOfStock.setStockQuantity(0);
        outOfStock.setActive(true);
        outOfStock.setArchived(false);

        when(productRepository.findByIdAndArchivedFalse(1L)).thenReturn(Optional.of(p1));
        when(productRepository.findAvailableCatalogProducts()).thenReturn(List.of(p1, p2, outOfStock));

        List<RecommendationResponse> similar = recommendationService.getSimilarProducts(1L, 10);

        assertEquals(1, similar.size());
        assertEquals("P2", similar.get(0).sku());
        assertTrue(similar.stream().noneMatch(r -> "P3-OOS".equals(r.sku())));
    }
}
