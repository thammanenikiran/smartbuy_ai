package com.smartbuy.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartbuy.entity.*;
import com.smartbuy.enums.Role;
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

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RecommendationEngineIntegrationTest {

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
    private UserInteractionRepository interactionRepository;

    @Autowired
    private CustomerPreferenceRepository preferenceRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private User alice;
    private User bob;
    private User coldUser;
    private String aliceJwt;
    private String coldUserJwt;
    private Product headphones;
    private Product earbuds;
    private Product runningShoes;
    private Product outOfStockHeadphones;

    @BeforeEach
    void setUp() {
        alice = createUser("alice@smartbuy.ai", "9111111111", Role.CUSTOMER);
        bob = createUser("bob@smartbuy.ai", "9222222222", Role.CUSTOMER);
        coldUser = createUser("cold@smartbuy.ai", "9333333333", Role.CUSTOMER);

        aliceJwt = jwtService.generateToken(alice);
        coldUserJwt = jwtService.generateToken(coldUser);
    }

    private User createUser(String email, String phone, Role role) {
        User u = new User();
        u.setFullName(email);
        u.setEmail(email);
        u.setPhoneNumber(phone);
        u.setPassword(passwordEncoder.encode("Pass1234!"));
        u.setRole(role);
        u.setActive(true);
        return userRepository.save(u);
    }

    private void seedCatalog() {
        Category audio = categoryRepository.save(new Category("Audio", "audio", "Audio gear", null));
        Category footwear = categoryRepository.save(new Category("Footwear", "footwear", "Shoes", null));
        Brand sound = brandRepository.save(new Brand("SoundWave", "soundwave", "Audio", null));
        Brand stride = brandRepository.save(new Brand("StridePro", "stridepro", "Sports", null));

        headphones = saveProduct("REC-HD-1", "Wireless Noise Cancelling Headphones", audio, sound, "3000.00", 10, 4.8, 50, "wireless,audio,bluetooth");
        earbuds = saveProduct("REC-EB-2", "Wireless Bluetooth Earbuds", audio, sound, "2500.00", 12, 4.6, 30, "wireless,audio,bluetooth");
        runningShoes = saveProduct("REC-SH-3", "Marathon Running Shoes", footwear, stride, "3500.00", 8, 4.2, 10, "running,sports,shoes");
        outOfStockHeadphones = saveProduct("REC-OOS-4", "Wireless Studio Headphones OOS", audio, sound, "4000.00", 0, 5.0, 999, "wireless,audio,studio");
    }

    private Product saveProduct(String sku, String name, Category cat, Brand brand, String price, int stock, double rating, int reviews, String tags) {
        Product p = new Product();
        p.setSku(sku);
        p.setName(name);
        p.setCategory(cat);
        p.setBrand(brand);
        p.setPrice(new BigDecimal(price));
        p.setStockQuantity(stock);
        p.setReservedStock(0);
        p.setAverageRating(rating);
        p.setReviewCount(reviews);
        p.setTags(tags);
        p.setActive(true);
        p.setArchived(false);
        return productRepository.save(p);
    }

    @Test
    @DisplayName("Empty database returns empty recommendation lists without fabricated products")
    void testEmptyDatabaseReturnsEmptyRecommendations() throws Exception {
        mockMvc.perform(get("/api/recommendations/trending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        mockMvc.perform(get("/api/recommendations/personalized")
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    @DisplayName("Content-based, collaborative filtering, hybrid scoring & out-of-stock exclusion")
    void testHybridAndOutOfStockExclusion() throws Exception {
        seedCatalog();

        // Bob interacted with BOTH headphones & earbuds (collaborative co-occurrence signal)
        interactionRepository.save(new UserInteraction(bob, headphones, UserInteraction.InteractionType.PURCHASE, "test"));
        interactionRepository.save(new UserInteraction(bob, earbuds, UserInteraction.InteractionType.PURCHASE, "test"));
        // Bob also interacted with out-of-stock item — must NEVER be recommended!
        interactionRepository.save(new UserInteraction(bob, outOfStockHeadphones, UserInteraction.InteractionType.PURCHASE, "test"));

        // Alice records VIEW interaction on headphones via HTTP API
        mockMvc.perform(post("/api/interactions")
                        .header("Authorization", "Bearer " + aliceJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + headphones.getId() + ",\"interactionType\":\"VIEW\",\"context\":\"product_page\"}"))
                .andExpect(status().isOk());

        // Personalized recommendations for Alice must rank Wireless Earbuds #1 and exclude out-of-stock headphones!
        MvcResult recRes = mockMvc.perform(get("/api/recommendations/personalized?limit=10")
                        .header("Authorization", "Bearer " + aliceJwt))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode data = objectMapper.readTree(recRes.getResponse().getContentAsString()).get("data");
        assertEquals(2, data.size(), "Only in-stock non-interacted items (earbuds & shoes) should appear");
        assertEquals("REC-EB-2", data.get(0).get("sku").asText(), "Collaborative + content-similar earbuds should rank first");
        for (JsonNode item : data) {
            assertNotEquals("REC-OOS-4", item.get("sku").asText(), "Out-of-stock item must be excluded");
        }

        // Similar products for headphones must rank earbuds ahead of shoes and exclude OOS
        MvcResult simRes = mockMvc.perform(get("/api/recommendations/similar/" + headphones.getId()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode simData = objectMapper.readTree(simRes.getResponse().getContentAsString()).get("data");
        assertEquals(1, simData.size(), "Shoes have low/zero similarity with audio headphones, OOS excluded");
        assertEquals("REC-EB-2", simData.get(0).get("sku").asText());

        // Trending must exclude out-of-stock item even though it has 999 reviews!
        MvcResult trendRes = mockMvc.perform(get("/api/recommendations/trending"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode trendData = objectMapper.readTree(trendRes.getResponse().getContentAsString()).get("data");
        assertEquals(3, trendData.size());
        for (JsonNode item : trendData) {
            assertNotEquals("REC-OOS-4", item.get("sku").asText());
        }

        // Frequently bought together must exclude out-of-stock item
        MvcResult fbtRes = mockMvc.perform(get("/api/recommendations/frequently-bought-together/" + headphones.getId()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode fbtData = objectMapper.readTree(fbtRes.getResponse().getContentAsString()).get("data");
        assertEquals(1, fbtData.size());
        assertEquals("REC-EB-2", fbtData.get(0).get("sku").asText());
    }

    @Test
    @DisplayName("Cold-start preferences and recommendation feedback CTR metrics")
    void testColdStartAndFeedbackMetrics() throws Exception {
        seedCatalog();

        CustomerPreference pref = new CustomerPreference();
        pref.setUser(coldUser);
        pref.setPreferredCategories("Footwear");
        preferenceRepository.save(pref);

        // Cold start user with Footwear preference gets running shoes
        mockMvc.perform(get("/api/recommendations/personalized?limit=5")
                        .header("Authorization", "Bearer " + coldUserJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].sku").value("REC-SH-3"));

        // Record recommendation feedback (2 impressions, 1 click)
        mockMvc.perform(post("/api/recommendations/feedback")
                        .header("Authorization", "Bearer " + coldUserJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + runningShoes.getId() + ",\"recommendationType\":\"HYBRID\",\"action\":\"IMPRESSION\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/recommendations/feedback")
                        .header("Authorization", "Bearer " + coldUserJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + runningShoes.getId() + ",\"recommendationType\":\"HYBRID\",\"action\":\"IMPRESSION\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/recommendations/feedback")
                        .header("Authorization", "Bearer " + coldUserJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + runningShoes.getId() + ",\"recommendationType\":\"HYBRID\",\"action\":\"CLICK\"}"))
                .andExpect(status().isOk());

        User admin = createUser("rec-admin@smartbuy.ai", "9444444444", Role.ADMIN);
        String adminJwt = jwtService.generateToken(admin);

        mockMvc.perform(get("/api/admin/analytics/recommendations")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalImpressions").value(2))
                .andExpect(jsonPath("$.data.totalClicks").value(1))
                .andExpect(jsonPath("$.data.clickThroughRate").value(50.0));
    }
}
