package com.smartbuy.dto.response;

import java.util.List;

public record ChatMessageResponse(
        Long conversationId,
        String sender,
        String message,
        String intent,
        List<String> suggestedActions,
        String timestamp
) {
}
