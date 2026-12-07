package com.smartbuy.integration;

import com.smartbuy.entity.*;
import com.smartbuy.enums.Role;
import com.smartbuy.repository.*;
import com.smartbuy.security.JwtService;
import com.smartbuy.service.OrderService;
import com.smartbuy.dto.request.CheckoutRequest;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class SecurityAndConcurrencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private ShipmentRepository shipmentRepository;

    @Autowired
    private ComplaintRepository complaintRepository;

    @Autowired
    private ChatbotConversationRepository conversationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private OrderService orderService;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    private User victim;
    private User attacker;
    private String victimJwt;
    private String attackerJwt;

    @BeforeEach
    void setUp() {
        victim = createUser("victim@smartbuy.ai", "9100000001", Role.CUSTOMER);
        attacker = createUser("attacker@smartbuy.ai", "9100000002", Role.CUSTOMER);
        victimJwt = jwtService.generateToken(victim);
        attackerJwt = jwtService.generateToken(attacker);
    }

    private User createUser(String email, String phone, Role role) {
        User u = new User();
        u.setFullName(email);
        u.setEmail(email);
        u.setPhoneNumber(phone);
        u.setPassword(passwordEncoder.encode("SecretPass123!"));
        u.setRole(role);
        u.setActive(true);
        return userRepository.save(u);
    }

    @Test
    @DisplayName("Security: Unauthorized, invalid/expired JWT, customer-to-admin escalation, SQL injection, invalid params")
    void testSecurityProtections() throws Exception {
        // 1. Unauthorized access
        mockMvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/cart")).andExpect(status().isUnauthorized());

        // 2. Expired JWT token
        String expiredJwt = Jwts.builder()
                .subject(victim.getEmail())
                .issuedAt(new Date(System.currentTimeMillis() - 100000))
                .expiration(new Date(System.currentTimeMillis() - 50000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret)), Jwts.SIG.HS256)
                .compact();
        mockMvc.perform(get("/api/customers/me")
                        .header("Authorization", "Bearer " + expiredJwt))
                .andExpect(status().isUnauthorized());

        // 3. Customer access to Admin endpoints -> 403 Forbidden
        mockMvc.perform(get("/api/admin/dashboard")
                        .header("Authorization", "Bearer " + victimJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/products")
                        .header("Authorization", "Bearer " + victimJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        // 4. SQL Injection probes do not bypass queries or trigger 500
        mockMvc.perform(get("/api/products/search")
                        .param("query", "' OR '1'='1' --"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"victim@smartbuy.ai' OR 1=1 --\",\"password\":\"anything\"}"))
                .andExpect(status().isBadRequest());

        // 5. Invalid request parameters return 400 (not 500)
        mockMvc.perform(get("/api/products?sort=nonExistentField"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));

        // 6. Duplicate registration returns 409 Conflict
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Victim Clone\",\"email\":\"victim@smartbuy.ai\",\"phoneNumber\":\"9998887776\",\"password\":\"SecretPass123!\"}"))
                .andExpect(status().isConflict());

        // 7. Sensitive information never exposed in responses
        mockMvc.perform(get("/api/customers/me")
                        .header("Authorization", "Bearer " + victimJwt))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString(jwtSecret))));
    }

    @Test
    @DisplayName("Security: Cross-customer IDOR blocked on Orders, Shipments, Complaints & Chatbot")
    void testCrossCustomerIdorBlocked() throws Exception {
        Order order = new Order();
        order.setOrderNumber("ORD-VICTIM-1");
        order.setUser(victim);
        order.setStatus(Order.OrderStatus.CONFIRMED);
        order.setPaymentStatus(Order.PaymentStatus.PENDING);
        order.setPaymentMethod("COD");
        order.setDeliveryAddressSnapshot("Victim Secret Address");
        order.setSubtotal(new BigDecimal("100.00"));
        order.setTotalAmount(new BigDecimal("150.00"));
        order = orderRepository.save(order);

        Shipment shipment = new Shipment();
        shipment.setOrder(order);
        shipment.setTrackingNumber("SBX-VICTIM-1");
        shipment.setStatus(Shipment.ShipmentStatus.IN_TRANSIT);
        shipment = shipmentRepository.save(shipment);

        Complaint complaint = new Complaint();
        complaint.setReferenceNumber("CMP-VICTIM-1");
        complaint.setUser(victim);
        complaint.setCategory("ORDER_ISSUE");
        complaint.setTitle("Private dispute");
        complaint.setDescription("Sensitive dispute details");
        complaint = complaintRepository.save(complaint);

        ChatbotConversation conv = conversationRepository.save(new ChatbotConversation(victim, "Private Chat"));

        // Attacker tries to access Victim's order, cancel it, track shipment, read/reply complaint, or hijack chat
        mockMvc.perform(get("/api/orders/" + order.getId())
                        .header("Authorization", "Bearer " + attackerJwt))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/orders/" + order.getId() + "/cancel")
                        .header("Authorization", "Bearer " + attackerJwt))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/orders/" + order.getId() + "/tracking")
                        .header("Authorization", "Bearer " + attackerJwt))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/shipments/" + shipment.getId())
                        .header("Authorization", "Bearer " + attackerJwt))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/complaints/" + complaint.getId())
                        .header("Authorization", "Bearer " + attackerJwt))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/complaints/" + complaint.getId() + "/messages")
                        .header("Authorization", "Bearer " + attackerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Injected message\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/chatbot/message")
                        .header("Authorization", "Bearer " + attackerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":" + conv.getId() + ",\"message\":\"Hijack\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Concurrency: Concurrent checkout for last 1 stock unit allows at most 1 order (no overselling)")
    void testConcurrentInventoryRaceConditionPrevented() throws Exception {
        Category cat = categoryRepository.save(new Category("Limited", "limited", "Limited", null));
        Product limited = new Product();
        limited.setSku("RACE-1");
        limited.setName("Limited Item");
        limited.setCategory(cat);
        limited.setPrice(new BigDecimal("1000.00"));
        limited.setStockQuantity(1);
        limited.setReservedStock(0);
        limited.setActive(true);
        limited.setArchived(false);
        limited = productRepository.save(limited);

        Address addr1 = saveAddress(victim);
        Address addr2 = saveAddress(attacker);
        setupCart(victim, limited, 1);
        setupCart(attacker, limited, 1);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger(0);
        AtomicInteger failures = new AtomicInteger(0);

        List<Callable<Void>> tasks = new ArrayList<>();
        tasks.add(() -> runConcurrentCheckout(victim.getEmail(), addr1.getId(), ready, start, successes, failures));
        tasks.add(() -> runConcurrentCheckout(attacker.getEmail(), addr2.getId(), ready, start, successes, failures));

        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> task : tasks) {
            futures.add(pool.submit(task));
        }
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        for (Future<Void> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        Product reloaded = productRepository.findById(limited.getId()).orElseThrow();
        assertEquals(1, successes.get(), "Exactly 1 concurrent checkout should succeed");
        assertEquals(1, failures.get(), "Second concurrent checkout must fail due to stock lock");
        assertTrue(reloaded.getReservedStock() <= reloaded.getStockQuantity(), "Stock must never be oversold");
        assertEquals(1, reloaded.getReservedStock());
    }

    private Void runConcurrentCheckout(
            String email,
            Long addressId,
            CountDownLatch ready,
            CountDownLatch start,
            AtomicInteger successes,
            AtomicInteger failures) throws InterruptedException {
        ready.countDown();
        start.await(5, TimeUnit.SECONDS);
        try {
            CheckoutRequest req = new CheckoutRequest();
            req.setDeliveryAddressId(addressId);
            req.setPaymentMethod("COD");
            orderService.checkout(email, req);
            successes.incrementAndGet();
        } catch (Exception ex) {
            failures.incrementAndGet();
        }
        return null;
    }

    private Address saveAddress(User user) {
        Address a = new Address();
        a.setUser(user);
        a.setRecipientName(user.getFullName());
        a.setPhoneNumber(user.getPhoneNumber());
        a.setAddressLine1("100 Test St");
        a.setCity("Bengaluru");
        a.setState("Karnataka");
        a.setPostalCode("560001");
        a.setDefault(true);
        return addressRepository.save(a);
    }

    private void setupCart(User user, Product product, int qty) {
        Cart cart = cartRepository.save(new Cart(user));
        cartItemRepository.save(new CartItem(cart, product, qty));
    }
}
