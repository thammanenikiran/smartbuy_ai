package com.smartbuy.repository;

import com.smartbuy.entity.ChatMessage;
import com.smartbuy.entity.ChatbotConversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByConversationOrderByTimestampAsc(ChatbotConversation conversation);
}
