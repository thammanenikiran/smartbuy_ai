package com.smartbuy.service.impl;

import com.smartbuy.dto.request.ChatMessageRequest;
import com.smartbuy.dto.response.ChatMessageResponse;
import com.smartbuy.dto.response.ConversationResponse;
import com.smartbuy.entity.*;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.*;
import com.smartbuy.service.ChatbotService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ChatbotServiceImpl implements ChatbotService {

    private final ChatbotConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final ShipmentRepository shipmentRepository;
    private final ProductRepository productRepository;

    public ChatbotServiceImpl(
            ChatbotConversationRepository conversationRepository,
            ChatMessageRepository messageRepository,
            UserRepository userRepository,
            OrderRepository orderRepository,
            ShipmentRepository shipmentRepository,
            ProductRepository productRepository) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.shipmentRepository = shipmentRepository;
        this.productRepository = productRepository;
    }

    @Override
    @Transactional
    public ChatMessageResponse processMessage(String userEmail, ChatMessageRequest request) {
        User user = null;
        if (userEmail != null && !userEmail.isBlank()) {
            user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT)).orElse(null);
        }

        ChatbotConversation conversation;
        if (request.getConversationId() != null) {
            if (user != null) {
                conversation = conversationRepository.findByIdAndUser(request.getConversationId(), user)
                        .orElseThrow(() -> new ResourceNotFoundException("Conversation not found or does not belong to you"));
            } else {
                throw new ResourceNotFoundException("Conversation not found");
            }
        } else {
            conversation = conversationRepository.save(new ChatbotConversation(user, "Support Session"));
        }

        String userText = request.getMessage().trim();
        String lower = userText.toLowerCase(Locale.ROOT);

        // Record User Message
        ChatMessage userMsg = new ChatMessage(conversation, "USER", userText, "USER_INPUT");
        messageRepository.save(userMsg);
        conversation.getMessages().add(userMsg);

        // Determine intent and query real backend records
        String botReply;
        String detectedIntent;
        List<String> suggestions = new ArrayList<>();

        if (lower.contains("order") || lower.contains("track") || lower.contains("status") || lower.contains("where is")) {
            detectedIntent = "ORDER_TRACKING";
            botReply = handleOrderTracking(user, userText);
            suggestions.addAll(List.of("Track another order", "Contact support", "Browse products"));

        } else if (lower.contains("recommend") || lower.contains("suggest") || lower.contains("popular") || lower.contains("trending")) {
            detectedIntent = "RECOMMENDATION";
            botReply = handleRecommendations();
            suggestions.addAll(List.of("View top electronics", "Special offers", "Personalized picks"));

        } else if (lower.contains("cancel")) {
            detectedIntent = "CANCELLATION";
            botReply = handleCancellation(user);
            suggestions.addAll(List.of("View my orders", "Return policy", "Support help"));

        } else if (lower.contains("return") || lower.contains("refund")) {
            detectedIntent = "RETURNS";
            botReply = "SmartBuy AI Return Policy: Products delivered within the last 7 days are eligible for return if unused and in original packaging. "
                    + "To request a return, open your delivered order in the Orders tab and click 'Request Return'. Once verified, refunds are processed within 2-3 business days.";
            suggestions.addAll(List.of("View delivered orders", "File complaint", "Contact help"));

        } else if (lower.contains("complaint") || lower.contains("issue") || lower.contains("damage") || lower.contains("defect")) {
            detectedIntent = "COMPLAINT";
            botReply = "I am sorry to hear you experienced an issue. You can file an official complaint directly under our Complaints section. "
                    + "Every complaint is assigned a tracking reference and reviewed by our administrator team.";
            suggestions.addAll(List.of("File a complaint", "Track complaints", "Talk to human agent"));

        } else if (lower.contains("search") || lower.contains("find") || lower.contains("price of") || lower.contains("buy")) {
            detectedIntent = "PRODUCT_SEARCH";
            botReply = handleProductSearch(userText);
            suggestions.addAll(List.of("Filter by price", "Browse categories", "Cart summary"));

        } else if (lower.contains("delivery") || lower.contains("shipping") || lower.contains("cod") || lower.contains("payment")) {
            detectedIntent = "FAQ";
            botReply = "SmartBuy AI Logistics & Payment: We offer standard delivery across India (2-4 business days). "
                    + "Free delivery applies on orders above INR 500 (INR 50 charge otherwise). We support Cash on Delivery (COD) and secure Online Payments.";
            suggestions.addAll(List.of("Payment methods", "Browse catalog", "Help center"));

        } else {
            detectedIntent = "GENERAL_ASSISTANCE";
            botReply = "Hello! I am your SmartBuy AI Customer Assistant. I can help you with:\n"
                    + "• Real-time order tracking & status\n"
                    + "• Product search & stock availability\n"
                    + "• Personalized AI recommendations\n"
                    + "• Order cancellations & returns\n"
                    + "• Submitting and tracking complaints\n"
                    + "How may I assist you today?";
            suggestions.addAll(List.of("Track my order", "Popular recommendations", "Help center"));
        }

        // Record Bot Message
        ChatMessage botMsg = new ChatMessage(conversation, "BOT", botReply, detectedIntent);
        messageRepository.save(botMsg);
        conversation.getMessages().add(botMsg);

        return new ChatMessageResponse(
                conversation.getId(),
                "BOT",
                botReply,
                detectedIntent,
                suggestions,
                Instant.now().toString()
        );
    }

    private String handleOrderTracking(User user, String query) {
        if (user == null) {
            return "Please log in to your SmartBuy AI account to view your live orders and tracking updates.";
        }

        // Check if query contains an explicit order number pattern (e.g. ORD-12345678-ABCD)
        Pattern pattern = Pattern.compile("ORD-\\d+-[A-Z0-9]+", Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(query);

        Order order = null;
        if (matcher.find()) {
            String extractedNumber = matcher.group();
            order = orderRepository.findByOrderNumber(extractedNumber).orElse(null);
        }

        if (order == null) {
            var orders = orderRepository.findByUserOrderByCreatedAtDesc(user, PageRequest.of(0, 1)).getContent();
            if (!orders.isEmpty()) {
                order = orders.get(0);
            }
        }

        if (order == null) {
            return "You do not have any orders placed yet on SmartBuy AI. Browse our catalog to place your first order!";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Order #").append(order.getOrderNumber())
                .append(" is currently ").append(order.getStatus())
                .append(". Total amount: INR ").append(order.getTotalAmount())
                .append(" (").append(order.getPaymentMethod()).append(").");

        var shipmentOpt = shipmentRepository.findByOrder(order);
        if (shipmentOpt.isPresent()) {
            Shipment s = shipmentOpt.get();
            sb.append("\nTracking Number: ").append(s.getTrackingNumber())
                    .append(" (Carrier: ").append(s.getCarrierName()).append(")")
                    .append("\nShipment Status: ").append(s.getStatus());
            if (s.getEstimatedDeliveryDate() != null) {
                sb.append("\nEstimated Delivery: ").append(s.getEstimatedDeliveryDate().toLocalDate());
            }
        } else {
            sb.append("\nShipment is currently being packed at our fulfillment center.");
        }

        return sb.toString();
    }

    private String handleCancellation(User user) {
        if (user == null) {
            return "Please log in to manage your order cancellations.";
        }

        var orders = orderRepository.findByUserOrderByCreatedAtDesc(user, PageRequest.of(0, 1)).getContent();
        if (orders.isEmpty()) {
            return "You do not have any active orders to cancel.";
        }

        Order latest = orders.get(0);
        if (latest.getStatus() == Order.OrderStatus.PENDING_PAYMENT
                || latest.getStatus() == Order.OrderStatus.CONFIRMED
                || latest.getStatus() == Order.OrderStatus.PROCESSING
                || latest.getStatus() == Order.OrderStatus.PACKED) {

            return "Your order #" + latest.getOrderNumber() + " is currently " + latest.getStatus()
                    + " and is eligible for cancellation. You can cancel it directly in the Orders tab with one click, and any reserved stock will be immediately released.";
        } else {
            return "Your latest order #" + latest.getOrderNumber() + " is already " + latest.getStatus()
                    + " and cannot be cancelled automatically. If delivered, you can request a return instead.";
        }
    }

    private String handleRecommendations() {
        var trending = productRepository.findTrendingProducts(PageRequest.of(0, 3));
        if (trending.isEmpty()) {
            return "Our catalog is currently being updated with fresh recommendations. Check back shortly!";
        }

        StringBuilder sb = new StringBuilder("Here are top recommended products currently trending on SmartBuy AI:\n");
        for (Product p : trending) {
            sb.append("• ").append(p.getName()).append(" - INR ").append(p.getEffectivePrice())
                    .append(" (Rating: ").append(p.getAverageRating()).append("★, ")
                    .append(p.getAvailableStock() > 0 ? "In Stock" : "Out of Stock").append(")\n");
        }
        return sb.toString().trim();
    }

    private String handleProductSearch(String query) {
        String cleaned = query.replaceAll("(?i)(search|find|price of|buy|for|me|looking|show)", "").trim();
        if (cleaned.isBlank()) {
            return "What product or category are you looking for? (e.g. 'Laptop', 'Headphones', 'Sneakers')";
        }

        var results = productRepository.searchProducts(cleaned, PageRequest.of(0, 3)).getContent();
        if (results.isEmpty()) {
            return "We couldn't find any products matching '" + cleaned + "'. Try browsing our categories or searching for different keywords.";
        }

        StringBuilder sb = new StringBuilder("Found products matching '").append(cleaned).append("':\n");
        for (Product p : results) {
            sb.append("• ").append(p.getName()).append(" - INR ").append(p.getEffectivePrice())
                    .append(" (").append(p.getAvailableStock() > 0 ? "In Stock" : "Out of Stock").append(")\n");
        }
        return sb.toString().trim();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ConversationResponse> getUserConversations(String userEmail, Pageable pageable) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        return conversationRepository.findByUserOrderByCreatedAtDesc(user, pageable)
                .map(ConversationResponse::fromEntity);
    }

    @Override
    @Transactional(readOnly = true)
    public ConversationResponse getConversationById(String userEmail, Long conversationId) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        ChatbotConversation conv = conversationRepository.findByIdAndUser(conversationId, user)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found with ID: " + conversationId));

        return ConversationResponse.fromEntity(conv);
    }
}
