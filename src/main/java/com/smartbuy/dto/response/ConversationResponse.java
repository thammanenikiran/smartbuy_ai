package com.smartbuy.dto.response;

import com.smartbuy.entity.ChatbotConversation;

import java.time.LocalDateTime;
import java.util.List;

public record ConversationResponse(
        Long id,
        String title,
        LocalDateTime createdAt,
        List<ChatMessageDetail> messages
) {
    public record ChatMessageDetail(
            Long id,
            String sender,
            String content,
            String intent,
            String timestamp
    ) {
    }

    public static ConversationResponse fromEntity(ChatbotConversation conv) {
        List<ChatMessageDetail> msgs = conv.getMessages().stream()
                .map(m -> new ChatMessageDetail(
                        m.getId(),
                        m.getSender(),
                        m.getContent(),
                        m.getIntent(),
                        m.getTimestamp().toString()
                ))
                .toList();

        return new ConversationResponse(
                conv.getId(),
                conv.getTitle(),
                conv.getCreatedAt(),
                msgs
        );
    }
}
