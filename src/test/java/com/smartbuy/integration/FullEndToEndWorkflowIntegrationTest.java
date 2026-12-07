package com.smartbuy.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartbuy.entity.User;
import com.smartbuy.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class FullEndToEndWorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    private static String adminToken;
    private static String customerToken;
    private static String customerRefreshToken;
    private static Long categoryId;
    private static Long brandId;
    private static Long productId;
    private static Long secondProductId;
    private static Long addressId;
    private static Long cartItemId;
    private static Long orderId;
    private static Long secondOrderId;
    private static Long shipmentId;
    private static Long complaintId;
    private static Long conversationId;

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    @Order(1)
    @DisplayName("01. Verify Health, Swagger UI, OpenAPI Docs, and Empty DB Catalog")
    void step01_environmentAndSwaggerCheck() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("SmartBuy AI"))
                .andExpect(jsonPath("$.status").value("RUNNING"));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").value(startsWith("3.")));

        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(0)));

        mockMvc.perform(get("/api/recommendations/trending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    @Order(2)
    @DisplayName("02. Admin Login & Controlled Secondary Admin Creation")
    void step02_adminAuthAndProvisioning() throws Exception {
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bootstrap-admin@smartbuy.ai\",\"password\":\"BootstrapAdmin123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        adminToken = readJson(loginRes).get("token").asText();

        mockMvc.perform(post("/api/admin/users/admin")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Ops Admin\",\"email\":\"ops-admin@smartbuy.ai\",\"phoneNumber\":\"9888877777\",\"password\":\"OpsAdmin123!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.phoneVerified").value(false));
    }

    @Test
    @Order(3)
    @DisplayName("03. Admin Creates & Updates Category, Brand, Products, Inventory & Coupons")
    void step03_catalogAndCouponSetup() throws Exception {
        MvcResult catRes = mockMvc.perform(post("/api/admin/categories")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Electronics\",\"description\":\"Gadgets and audio\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        categoryId = readJson(catRes).get("data").get("id").asLong();

        mockMvc.perform(put("/api/admin/categories/" + categoryId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Consumer Electronics\",\"description\":\"Updated audio and tech\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Consumer Electronics"));

        mockMvc.perform(get("/api/categories")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(1))));
        mockMvc.perform(get("/api/categories/" + categoryId)).andExpect(status().isOk());

        MvcResult brandRes = mockMvc.perform(post("/api/admin/brands")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"SoundMaster\",\"description\":\"Premium audio\",\"logoUrl\":\"https://example.com/logo.png\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        brandId = readJson(brandRes).get("data").get("id").asLong();

        mockMvc.perform(get("/api/brands")).andExpect(status().isOk());
        mockMvc.perform(get("/api/brands/" + brandId)).andExpect(status().isOk());

        MvcResult prodRes = mockMvc.perform(post("/api/admin/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"SM-ANC-100\",\"name\":\"SoundMaster ANC Headphones\",\"description\":\"Wireless noise cancelling\",\"categoryId\":" + categoryId + ",\"brandId\":" + brandId + ",\"price\":2000.00,\"discountPercentage\":10.00,\"initialStock\":5,\"tags\":\"wireless,headphones,audio\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.effectivePrice").value(1800.00))
                .andReturn();
        productId = readJson(prodRes).get("data").get("id").asLong();

        // Create second product for wishlist/cancel/archive tests
        MvcResult prod2Res = mockMvc.perform(post("/api/admin/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sku\":\"SM-BUD-200\",\"name\":\"SoundMaster Wireless Earbuds\",\"description\":\"Bluetooth earbuds\",\"categoryId\":" + categoryId + ",\"brandId\":" + brandId + ",\"price\":1000.00,\"discountPercentage\":0.00,\"initialStock\":20,\"tags\":\"wireless,earbuds,audio\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        secondProductId = readJson(prod2Res).get("data").get("id").asLong();

        // Update product and inventory
        mockMvc.perform(put("/api/admin/products/" + productId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"SoundMaster ANC Pro Headphones\",\"description\":\"Updated ANC headphones\",\"categoryId\":" + categoryId + ",\"brandId\":" + brandId + ",\"price\":2000.00,\"discountPercentage\":10.00,\"active\":true,\"tags\":\"wireless,headphones,audio\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("SoundMaster ANC Pro Headphones"));

        mockMvc.perform(patch("/api/admin/inventory/" + productId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantityChange\":5,\"reason\":\"Warehouse restock\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQuantity").value(10));

        mockMvc.perform(get("/api/admin/inventory?threshold=15")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(1))));

        // Test archive & restore on second product
        mockMvc.perform(delete("/api/admin/products/" + secondProductId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/products/" + secondProductId + "/restore")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // Create and toggle coupon
        MvcResult couponRes = mockMvc.perform(post("/api/admin/coupons")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"E2ESAVE10\",\"description\":\"10% off\",\"discountType\":\"PERCENTAGE\",\"discountValue\":10.00,\"minOrderAmount\":500.00,\"maxDiscountAmount\":500.00,\"validDays\":30,\"usageLimit\":100,\"perUserLimit\":2}"))
                .andExpect(status().isCreated())
                .andReturn();
        long couponId = readJson(couponRes).get("data").get("id").asLong();

        mockMvc.perform(get("/api/admin/coupons")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(1))));

        mockMvc.perform(patch("/api/admin/coupons/" + couponId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    @Order(4)
    @DisplayName("04. Customer Direct Registration (dev auto-active, verification=false), Login, Refresh, Profile & Address Management")
    void step04_customerOnboardingAndProfile() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"E2E Customer\",\"email\":\"e2e-cust@smartbuy.ai\",\"phoneNumber\":\"9876501234\",\"password\":\"CustPass123!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.phoneVerified").value(false))
                .andExpect(jsonPath("$.emailVerified").value(false));

        User registered = userRepository.findByEmail("e2e-cust@smartbuy.ai").orElseThrow();
        assertTrue(registered.isActive());
        assertFalse(registered.isPhoneVerified());
        assertFalse(registered.isEmailVerified());

        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"e2e-cust@smartbuy.ai\",\"password\":\"CustPass123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andReturn();
        JsonNode loginJson = readJson(loginRes);
        customerToken = loginJson.get("token").asText();
        customerRefreshToken = loginJson.get("refreshToken").asText();

        // Refresh token rotation
        MvcResult refreshRes = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + customerRefreshToken + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        customerToken = readJson(refreshRes).get("token").asText();
        customerRefreshToken = readJson(refreshRes).get("refreshToken").asText();

        // Profile, Preferences, Search History, Address CRUD
        mockMvc.perform(get("/api/customers/me")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("e2e-cust@smartbuy.ai"));

        mockMvc.perform(put("/api/customers/me")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"E2E Customer Updated\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("E2E Customer Updated"));

        mockMvc.perform(get("/api/customers/me/preferences")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/customers/me/preferences")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredCategories\":\"Consumer Electronics\",\"preferredBrands\":\"SoundMaster\",\"emailNotifications\":true,\"smsNotifications\":false,\"promotionalNotifications\":true}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/customers/me/history/search")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"ANC Headphones\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/customers/me/history/search")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0]").value("ANC Headphones"));

        MvcResult addrRes = mockMvc.perform(post("/api/customers/me/addresses")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientName\":\"E2E Customer\",\"phoneNumber\":\"9876501234\",\"addressLine1\":\"42 MG Road\",\"city\":\"Bengaluru\",\"state\":\"Karnataka\",\"postalCode\":\"560001\",\"country\":\"India\",\"addressType\":\"HOME\",\"default\":true}"))
                .andExpect(status().isCreated())
                .andReturn();
        addressId = readJson(addrRes).get("data").get("id").asLong();

        mockMvc.perform(get("/api/customers/me/addresses")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        mockMvc.perform(put("/api/customers/me/addresses/" + addressId)
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientName\":\"E2E Customer\",\"phoneNumber\":\"9876501234\",\"addressLine1\":\"42 MG Road Suite 2\",\"city\":\"Bengaluru\",\"state\":\"Karnataka\",\"postalCode\":\"560001\",\"country\":\"India\",\"addressType\":\"WORK\",\"default\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    @Order(5)
    @DisplayName("05. Browse Catalog, Wishlist, Cart, Coupon Validation & COD Checkout")
    void step05_browseWishlistCartAndCheckout() throws Exception {
        mockMvc.perform(get("/api/products?categoryId=" + categoryId + "&inStockOnly=true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(2)));

        mockMvc.perform(get("/api/products/search?query=ANC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].sku").value("SM-ANC-100"));

        mockMvc.perform(get("/api/products/" + productId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/products/" + productId + "/related"))
                .andExpect(status().isOk());

        // Wishlist CRUD
        MvcResult wishRes = mockMvc.perform(post("/api/wishlist/items")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + secondProductId + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        long wishItemId = readJson(wishRes).get("data").get("id").asLong();

        mockMvc.perform(get("/api/wishlist")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        mockMvc.perform(delete("/api/wishlist/items/" + wishItemId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        // Cart CRUD + Coupon
        MvcResult cartRes = mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + productId + ",\"quantity\":1}"))
                .andExpect(status().isCreated())
                .andReturn();
        cartItemId = readJson(cartRes).get("data").get("items").get(0).get("id").asLong();

        mockMvc.perform(put("/api/cart/items/" + cartItemId)
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.subtotal").value(3600.00));

        mockMvc.perform(post("/api/cart/coupon")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"couponCode\":\"E2ESAVE10\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.couponDiscount").value(360.00))
                .andExpect(jsonPath("$.data.finalPayableAmount").value(3240.00));

        // Checkout COD with Idempotency Key
        MvcResult orderRes = mockMvc.perform(post("/api/orders/checkout")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("X-Idempotency-Key", "e2e-idem-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryAddressId\":" + addressId + ",\"paymentMethod\":\"COD\",\"notes\":\"Ring bell\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.totalAmount").value(3240.00))
                .andReturn();
        orderId = readJson(orderRes).get("data").get("id").asLong();

        // Duplicate checkout with same idempotency key returns same order ID
        mockMvc.perform(post("/api/orders/checkout")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("X-Idempotency-Key", "e2e-idem-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryAddressId\":" + addressId + ",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(orderId));

        // Payment initiate for COD
        mockMvc.perform(post("/api/payments/initiate")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentMethod").value("COD"));
    }

    @Test
    @Order(6)
    @DisplayName("06. Admin Shipment, Delivery Tracking, Verified Review, Cancel Flow & Return Request")
    void step06_fulfillmentTrackingReviewAndReturn() throws Exception {
        mockMvc.perform(get("/api/admin/orders")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/orders/" + orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // Create Shipment
        MvcResult shipRes = mockMvc.perform(post("/api/admin/shipments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"carrierName\":\"SmartBuy Express\",\"estimatedDeliveryDays\":2}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("LABEL_CREATED"))
                .andReturn();
        shipmentId = readJson(shipRes).get("data").get("id").asLong();

        // Update shipment -> IN_TRANSIT -> DELIVERED
        mockMvc.perform(patch("/api/admin/shipments/" + shipmentId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_TRANSIT\",\"location\":\"Bengaluru Hub\",\"description\":\"Departed hub\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/admin/shipments/" + shipmentId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"location\":\"Customer Doorstep\",\"description\":\"Handed to customer\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DELIVERED"));

        // Customer delivery tracking
        mockMvc.perform(get("/api/orders/" + orderId + "/tracking")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.events", hasSize(3)));

        mockMvc.perform(get("/api/shipments/" + shipmentId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        // Submit review after delivery -> verifiedPurchase must be true!
        mockMvc.perform(post("/api/products/" + productId + "/reviews")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"comment\":\"Crystal clear ANC sound!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.verifiedPurchase").value(true));

        mockMvc.perform(get("/api/products/" + productId + "/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(1)));

        // Request return on delivered order
        mockMvc.perform(post("/api/orders/" + orderId + "/returns")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Color mismatch upon unboxing\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RETURN_REQUESTED"));

        // Place second COD order & test cancellation releasing stock
        mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + secondProductId + ",\"quantity\":1}"))
                .andExpect(status().isCreated());

        MvcResult ord2Res = mockMvc.perform(post("/api/orders/checkout")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryAddressId\":" + addressId + ",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        secondOrderId = readJson(ord2Res).get("data").get("id").asLong();

        mockMvc.perform(post("/api/orders/" + secondOrderId + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Ordered by mistake\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));
    }

    @Test
    @Order(7)
    @DisplayName("07. Customer Complaint, Admin Response, Chatbot & Admin Analytics Verification")
    void step07_complaintsChatbotAndAnalytics() throws Exception {
        // Customer files complaint
        MvcResult cmpRes = mockMvc.perform(post("/api/complaints")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"category\":\"DEFECTIVE_PRODUCT\",\"priority\":\"HIGH\",\"title\":\"Left earcup rattle\",\"description\":\"Noticed minor rattle inside left cup.\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andReturn();
        complaintId = readJson(cmpRes).get("data").get("id").asLong();

        mockMvc.perform(get("/api/complaints")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/complaints/" + complaintId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        // Admin views, replies, and resolves complaint
        mockMvc.perform(get("/api/admin/complaints")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/complaints/" + complaintId + "/messages")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Replacement pickup arranged.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("WAITING_FOR_CUSTOMER"));

        mockMvc.perform(patch("/api/admin/complaints/" + complaintId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"));

        // Customer support chatbot querying real order
        MvcResult chatRes = mockMvc.perform(post("/api/chatbot/message")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Where is my order?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.intent").value("ORDER_TRACKING"))
                .andReturn();
        conversationId = readJson(chatRes).get("data").get("conversationId").asLong();

        mockMvc.perform(get("/api/chatbot/conversations")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/chatbot/conversations/" + conversationId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        // Admin analytics & audit logs reflect real order revenue (3240.00) & customers
        mockMvc.perform(get("/api/admin/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalRevenue").value(3240.00))
                .andExpect(jsonPath("$.data.totalOrders").value(2));

        mockMvc.perform(get("/api/admin/analytics/sales")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalRevenue").value(3240.00));

        mockMvc.perform(get("/api/admin/analytics/customers")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/analytics/delivery")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deliveredShipments").value(1));

        mockMvc.perform(get("/api/admin/analytics/recommendations")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(greaterThanOrEqualTo(1))));

        // Admin customer listing & logout
        mockMvc.perform(get("/api/admin/customers")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + customerRefreshToken + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @Order(8)
    @DisplayName("08. Cover Remaining Cart, Address Delete, Order Status, Password Change, Admin Customer Toggle & Deactivation APIs")
    void step08_remainingEndpointCoverage() throws Exception {
        // Test cart coupon removal, item removal, and clear cart
        MvcResult addCartRes = mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + secondProductId + ",\"quantity\":1}"))
                .andExpect(status().isCreated())
                .andReturn();
        long tempCartItemId = readJson(addCartRes).get("data").get("items").get(0).get("id").asLong();

        mockMvc.perform(post("/api/cart/coupon")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"couponCode\":\"E2ESAVE10\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/cart/coupon")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.couponCode").isEmpty());

        mockMvc.perform(delete("/api/cart/items/" + tempCartItemId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/cart")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        // Test admin manual order status update (create 3rd order -> PROCESSING -> PACKED)
        mockMvc.perform(post("/api/cart/items")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + secondProductId + ",\"quantity\":1}"))
                .andExpect(status().isCreated());
        MvcResult ord3Res = mockMvc.perform(post("/api/orders/checkout")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryAddressId\":" + addressId + ",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long ord3Id = readJson(ord3Res).get("data").get("id").asLong();

        mockMvc.perform(patch("/api/admin/orders/" + ord3Id + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PROCESSING\",\"comment\":\"Packing in progress\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PROCESSING"));

        // Verify payment verification fails safely when Razorpay online payments are disabled
        mockMvc.perform(post("/api/payments/verify")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + ord3Id + ",\"paymentId\":\"pay_test_1\",\"signature\":\"invalid\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_OPERATION"));

        // Test add & delete second address
        MvcResult tempAddrRes = mockMvc.perform(post("/api/customers/me/addresses")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientName\":\"Temp\",\"phoneNumber\":\"9876501234\",\"addressLine1\":\"99 Side St\",\"city\":\"Mysuru\",\"state\":\"Karnataka\",\"postalCode\":\"570001\",\"default\":false}"))
                .andExpect(status().isCreated())
                .andReturn();
        long tempAddrId = readJson(tempAddrRes).get("data").get("id").asLong();

        mockMvc.perform(delete("/api/customers/me/addresses/" + tempAddrId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        // Test change-password and re-login with new password
        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"CustPass123!\",\"newPassword\":\"CustNewPass456!\"}"))
                .andExpect(status().isOk());

        MvcResult reloginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"e2e-cust@smartbuy.ai\",\"password\":\"CustNewPass456!\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String newCustToken = readJson(reloginRes).get("token").asText();
        long custUserId = readJson(reloginRes).get("userId").asLong();

        // Admin deactivate & reactivate customer, then customer self-deactivates
        mockMvc.perform(patch("/api/admin/customers/" + custUserId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));

        mockMvc.perform(patch("/api/admin/customers/" + custUserId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(true));

        mockMvc.perform(post("/api/customers/me/deactivate")
                        .header("Authorization", "Bearer " + newCustToken))
                .andExpect(status().isOk());
    }
}
