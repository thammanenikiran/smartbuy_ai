package com.smartbuy.repository;

import com.smartbuy.entity.ChatbotConversation;
import com.smartbuy.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ChatbotConversationRepository extends JpaRepository<ChatbotConversation, Long> {

    Page<ChatbotConversation> findByUserOrderByCreatedAtDesc(User user, Pageable pageable);

    Optional<ChatbotConversation> findByIdAndUser(Long id, User user);
}
