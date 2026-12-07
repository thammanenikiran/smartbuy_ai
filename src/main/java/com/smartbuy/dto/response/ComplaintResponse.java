package com.smartbuy.dto.response;

import com.smartbuy.entity.Complaint;

import java.time.LocalDateTime;
import java.util.List;

public record ComplaintResponse(
        Long id,
        String referenceNumber,
        Long orderId,
        String orderNumber,
        String customerEmail,
        String customerName,
        String category,
        String priority,
        String title,
        String description,
        String status,
        List<MessageResponse> messages,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public record MessageResponse(
            Long id,
            String senderEmail,
            String senderRole,
            String message,
            String timestamp
    ) {
    }

    public static ComplaintResponse fromEntity(Complaint c) {
        List<MessageResponse> msgs = c.getMessages().stream()
                .map(m -> new MessageResponse(
                        m.getId(),
                        m.getSenderEmail(),
                        m.getSenderRole(),
                        m.getMessage(),
                        m.getTimestamp().toString()
                ))
                .toList();

        return new ComplaintResponse(
                c.getId(),
                c.getReferenceNumber(),
                c.getOrder() != null ? c.getOrder().getId() : null,
                c.getOrder() != null ? c.getOrder().getOrderNumber() : null,
                c.getUser().getEmail(),
                c.getUser().getFullName(),
                c.getCategory(),
                c.getPriority(),
                c.getTitle(),
                c.getDescription(),
                c.getStatus().name(),
                msgs,
                c.getCreatedAt(),
                c.getUpdatedAt()
        );
    }
}
