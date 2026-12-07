package com.smartbuy.repository;

import com.smartbuy.entity.RecommendationFeedback;
import com.smartbuy.entity.User;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface RecommendationFeedbackRepository extends JpaRepository<RecommendationFeedback, Long> {

    long countByAction(String action);

    long countByRecommendationTypeAndAction(String recommendationType, String action);

    @Query("SELECT COUNT(rf) FROM RecommendationFeedback rf WHERE rf.action = :action AND rf.timestamp >= :since")
    long countByActionSince(@Param("action") String action, @Param("since") Instant since);

    @Query("SELECT COUNT(DISTINCT rf.user.id) FROM RecommendationFeedback rf WHERE rf.action IN :actions")
    long countDistinctUsersByActionIn(@Param("actions") List<String> actions);

    Optional<RecommendationFeedback> findTopByUserAndProductAndActionInAndTimestampAfterOrderByTimestampDesc(
            User user,
            com.smartbuy.entity.Product product,
            List<String> actions,
            Instant since
    );

    @Query("""
        SELECT rf.product.id, rf.product.sku, rf.product.name, COUNT(rf)
        FROM RecommendationFeedback rf
        WHERE rf.action = :action
        GROUP BY rf.product.id, rf.product.sku, rf.product.name
        ORDER BY COUNT(rf) DESC
    """)
    List<Object[]> findTopProductsByAction(@Param("action") String action, Pageable pageable);
}
