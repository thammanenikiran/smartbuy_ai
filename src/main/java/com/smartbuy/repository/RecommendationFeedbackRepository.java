package com.smartbuy.repository;

import com.smartbuy.entity.RecommendationFeedback;
import com.smartbuy.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;

@Repository
public interface RecommendationFeedbackRepository extends JpaRepository<RecommendationFeedback, Long> {

    long countByAction(String action);

    long countByRecommendationTypeAndAction(String recommendationType, String action);

    @Query("SELECT COUNT(rf) FROM RecommendationFeedback rf WHERE rf.action = :action AND rf.timestamp >= :since")
    long countByActionSince(@Param("action") String action, @Param("since") Instant since);
}
