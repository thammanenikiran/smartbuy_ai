package com.smartbuy.service;

import com.smartbuy.dto.request.ChatMessageRequest;
import com.smartbuy.dto.response.ChatMessageResponse;
import com.smartbuy.dto.response.ConversationResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ChatbotService {

    ChatMessageResponse processMessage(String userEmail, ChatMessageRequest request);

    Page<ConversationResponse> getUserConversations(String userEmail, Pageable pageable);

    ConversationResponse getConversationById(String userEmail, Long conversationId);
}
