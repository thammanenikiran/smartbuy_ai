package com.smartbuy.controller.support;

import com.smartbuy.dto.request.ChatMessageRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.ChatMessageResponse;
import com.smartbuy.dto.response.ConversationResponse;
import com.smartbuy.service.ChatbotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chatbot")
@Tag(name = "Customer Support Chatbot", description = "AI-Powered Customer Support Assistant APIs")
public class ChatbotController {

    private final ChatbotService chatbotService;

    public ChatbotController(ChatbotService chatbotService) {
        this.chatbotService = chatbotService;
    }

    @PostMapping("/message")
    @Operation(summary = "Send message to customer support chatbot")
    public ResponseEntity<ApiResponse<ChatMessageResponse>> sendMessage(
            Authentication authentication,
            @Valid @RequestBody ChatMessageRequest request) {
        String email = authentication != null ? authentication.getName() : null;
        ChatMessageResponse reply = chatbotService.processMessage(email, request);
        return ResponseEntity.ok(ApiResponse.ok(reply));
    }

    @GetMapping("/conversations")
    @Operation(summary = "List customer chatbot conversations (Paginated)")
    public ResponseEntity<ApiResponse<Page<ConversationResponse>>> getConversations(
            Authentication authentication,
            @PageableDefault(size = 10, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(chatbotService.getUserConversations(authentication.getName(), pageable)));
    }

    @GetMapping("/conversations/{id}")
    @Operation(summary = "Get full chatbot conversation history by ID")
    public ResponseEntity<ApiResponse<ConversationResponse>> getConversationById(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(chatbotService.getConversationById(authentication.getName(), id)));
    }
}
