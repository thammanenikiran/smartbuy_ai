package com.smartbuy.service;

import com.smartbuy.dto.request.ChatMessageRequest;
import com.smartbuy.dto.response.ChatMessageResponse;
import com.smartbuy.entity.ChatbotConversation;
import com.smartbuy.entity.ChatMessage;
import com.smartbuy.entity.User;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.*;
import com.smartbuy.service.impl.ChatbotServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatbotServiceTest {

    @Mock
    private ChatbotConversationRepository conversationRepository;

    @Mock
    private ChatMessageRepository messageRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ShipmentRepository shipmentRepository;

    @Mock
    private ProductRepository productRepository;

    private ChatbotService chatbotService;
    private User testUser;

    @BeforeEach
    void setUp() {
        chatbotService = new ChatbotServiceImpl(
                conversationRepository,
                messageRepository,
                userRepository,
                orderRepository,
                shipmentRepository,
                productRepository
        );

        testUser = new User();
        testUser.setEmail("bot-user@smartbuy.ai");
        testUser.setActive(true);
    }

    @Test
    @DisplayName("Process message detects recommendation intent and queries trending products")
    void testRecommendationIntent() {
        when(userRepository.findByEmail("bot-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(conversationRepository.save(any(ChatbotConversation.class))).thenAnswer(i -> i.getArgument(0));
        when(productRepository.findTrendingProducts(any())).thenReturn(List.of());

        ChatMessageRequest request = new ChatMessageRequest();
        request.setMessage("Can you recommend something popular?");

        ChatMessageResponse response = chatbotService.processMessage("bot-user@smartbuy.ai", request);

        assertNotNull(response);
        assertEquals("RECOMMENDATION", response.intent());
        assertNotNull(response.message());
        assertFalse(response.suggestedActions().isEmpty());
    }

    @Test
    @DisplayName("Process message detects order tracking intent")
    void testOrderTrackingIntent() {
        when(userRepository.findByEmail("bot-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(conversationRepository.save(any(ChatbotConversation.class))).thenAnswer(i -> i.getArgument(0));
        when(orderRepository.findByUserOrderByCreatedAtDesc(eq(testUser), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        ChatMessageRequest request = new ChatMessageRequest();
        request.setMessage("Where is my order?");

        ChatMessageResponse response = chatbotService.processMessage("bot-user@smartbuy.ai", request);

        assertNotNull(response);
        assertEquals("ORDER_TRACKING", response.intent());
        assertTrue(response.message().contains("orders"));
    }

    @Test
    @DisplayName("Customer cannot append message to another customer's chatbot conversation")
    void testCrossUserConversationRejected() {
        when(userRepository.findByEmail("bot-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(conversationRepository.findByIdAndUser(99L, testUser)).thenReturn(Optional.empty());

        ChatMessageRequest request = new ChatMessageRequest();
        request.setConversationId(99L);
        request.setMessage("Hello");

        assertThrows(ResourceNotFoundException.class,
                () -> chatbotService.processMessage("bot-user@smartbuy.ai", request));
    }
}
