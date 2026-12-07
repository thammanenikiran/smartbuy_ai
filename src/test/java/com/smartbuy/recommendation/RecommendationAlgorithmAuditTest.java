package com.smartbuy.recommendation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartbuy.entity.*;
import com.smartbuy.enums.Role;
import com.smartbuy.recommendation.algorithm.CosineSimilarity;
import com.smartbuy.recommendation.algorithm.HybridRecommendationCore;
import com.smartbuy.recommendation.scoring.RecommendationScoringConfig;
import com.smartbuy.repository.*;
import com.smartbuy.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RecommendationAlgorithmAuditTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private WishlistRepository wishlistRepository;

    @Autowired
    private UserInteractionRepository interactionRepository;

    @Autowired
    private RecommendationFeedbackRepository feedbackRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private User customer;
    private User peer;
    private User admin;
    private String customerJwt;
    private String adminJwt;

    private Product pAudio1;
    private Product pAudio2;
    private Product pCompute1;
    private Product pOos;
    private Product pInactive;

    @BeforeEach
    void setUp() {
        customer = createUser("audit-cust@smartbuy.ai", "9711111111", Role.CUSTOMER);
        peer = createUser("audit-peer@smartbuy.ai", "9722222222", Role.CUSTOMER);
        admin = createUser("audit-admin@smartbuy.ai", "9733333333", Role.ADMIN);
        customerJwt = jwtService.generateToken(customer);
        adminJwt = jwtService.generateToken(admin);

        Category audio = categoryRepository.save(new Category("Audio", "audio", "Audio gear", null));
        Category compute = categoryRepository.save(new Category("Laptops", "laptops", "Laptops", null));
        Brand sound = brandRepository.save(new Brand("SoundPro", "soundpro", "Audio", null));
        Brand devBook = brandRepository.save(new Brand("DevBook", "devbook", "Tech", null));

        pAudio1 = saveProduct("AUD-1", "Studio ANC Headphones", audio, sound, "4999.00", 15, true, 4.7, 35, "anc,wireless");
        pAudio2 = saveProduct("AUD-2", "Pro Wireless Earbuds", audio, sound, "2999.00", 10, true, 4.6, 20, "anc,wireless");
        pCompute1 = saveProduct("CMP-1", "Ultrabook Developer Laptop", compute, devBook, "74999.00", 8, true, 4.8, 45, "laptop,ssd");
        pOos = saveProduct("AUD-OOS", "ANC Flagship OOS", audio, sound, "8999.00", 0, true, 5.0, 200, "anc,wireless");
        pInactive = saveProduct("AUD-INACT", "ANC Discontinued", audio, sound, "1999.00", 20, false, 4.9, 150, "anc,wireless");
    }

    private User createUser(String email, String phone, Role role) {
        User u = new User();
        u.setFullName(email);
        u.setEmail(email);
        u.setPhoneNumber(phone);
        u.setPassword(passwordEncoder.encode("StrongPass!123"));
        u.setRole(role);
        u.setActive(true);
        return userRepository.save(u);
    }

    private Product saveProduct(String sku, String name, Category c, Brand b, String price, int stock, boolean active, double rating, int reviews, String tags) {
        Product p = new Product();
        p.setSku(sku);
        p.setName(name);
        p.setCategory(c);
        p.setBrand(b);
        p.setPrice(new BigDecimal(price));
        p.setStockQuantity(stock);
        p.setReservedStock(0);
        p.setActive(active);
        p.setArchived(false);
        p.setAverageRating(rating);
        p.setReviewCount(reviews);
        p.setTags(tags);
        return productRepository.save(p);
    }

    @Test
    @DisplayName("Customer similarity computes normalized peer cosine weights")
    void testCustomerSimilarity() {
        HybridRecommendationCore core = new HybridRecommendationCore(new CosineSimilarity(), new RecommendationScoringConfig());
        Map<Long, Double> target = Map.of(1L, 5.0, 2L, 3.0);
        Map<Long, Map<Long, Double>> peers = Map.of(
                100L, Map.of(1L, 5.0, 2L, 3.0, 3L, 4.0),
                101L, Map.of(99L, 5.0)
        );
        Map<Long, Double> cf = core.computeUserBasedCollaborativeScores(target, peers);
        assertEquals(1.0, cf.get(3L), 0.0001);
        assertFalse(cf.containsKey(99L));
    }

    @Test
    @DisplayName("Interaction dedup, wishlist/cart tracking, duplicate prevention, OOS/inactive filtering & latency")
    void testTrackingDedupDiversityAndPerformance() throws Exception {
        // Rapid duplicate VIEW interactions within dedup window must coalesce to 1 record
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/products/" + pAudio1.getId())
                            .header("Authorization", "Bearer " + customerJwt))
                    .andExpect(status().isOk());
        }
        assertEquals(1L, interactionRepository.count());

        // Wishlist & Search tracking persist real UserInteraction events
        mockMvc.perform(post("/api/wishlist/items")
                        .header("Authorization", "Bearer " + customerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + pCompute1.getId() + "}"))
                .andExpect(status().isCreated());
        assertEquals(2L, interactionRepository.count());

        // Peer bought both pAudio1 & pAudio2 + OOS + inactive items
        interactionRepository.save(new UserInteraction(peer, pAudio1, UserInteraction.InteractionType.PURCHASE, "test"));
        interactionRepository.save(new UserInteraction(peer, pAudio2, UserInteraction.InteractionType.PURCHASE, "test"));
        interactionRepository.save(new UserInteraction(peer, pOos, UserInteraction.InteractionType.PURCHASE, "test"));
        interactionRepository.save(new UserInteraction(peer, pInactive, UserInteraction.InteractionType.PURCHASE, "test"));

        long t0 = System.nanoTime();
        MvcResult recRes = mockMvc.perform(get("/api/recommendations/personalized?limit=10")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isOk())
                .andReturn();
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(elapsedMs < 2000, "Recommendation API latency should stay well under 2000ms (actual=" + elapsedMs + "ms)");

        JsonNode data = objectMapper.readTree(recRes.getResponse().getContentAsString()).get("data");
        Set<Long> returnedIds = new HashSet<>();
        for (JsonNode item : data) {
            long pid = item.get("productId").asLong();
            assertTrue(returnedIds.add(pid), "Duplicate productId must never be returned");
            assertNotEquals(pOos.getId().longValue(), pid);
            assertNotEquals(pInactive.getId().longValue(), pid);
        }
        assertTrue(returnedIds.contains(pAudio2.getId()));

        // Recommendation impression -> cart conversion attribution
        mockMvc.perform(post("/api/recommendations/feedback")
                        .header("Authorization", "Bearer " + customerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + pAudio2.getId() + ",\"recommendationType\":\"HYBRID\",\"action\":\"IMPRESSION\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", "Bearer " + customerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + pAudio2.getId() + ",\"quantity\":1}"))
                .andExpect(status().isCreated());
        assertEquals(1L, feedbackRepository.countByAction("CART"));
    }

    @Test
    @DisplayName("Recommendation & analytics authorization and invalid IDs fail safely")
    void testAuthorizationAndInvalidInputs() throws Exception {
        mockMvc.perform(get("/api/recommendations/personalized"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/recommendations/similar/999999"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/interactions")
                        .header("Authorization", "Bearer " + customerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":999999,\"interactionType\":\"VIEW\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/admin/analytics/recommendations"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/analytics/recommendations")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/analytics/recommendations/offline")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/analytics/recommendations/offline")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sufficientData").value(false));
    }
}
