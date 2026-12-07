package com.smartbuy.repository;

import com.smartbuy.entity.Product;
import com.smartbuy.entity.User;
import com.smartbuy.entity.UserInteraction;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface UserInteractionRepository extends JpaRepository<UserInteraction, Long> {

    List<UserInteraction> findByUserOrderByTimestampDesc(User user, Pageable pageable);

    boolean existsByUserAndProductAndInteractionTypeAndTimestampAfter(
            User user,
            Product product,
            UserInteraction.InteractionType interactionType,
            Instant since
    );

    @Query("SELECT ui FROM UserInteraction ui JOIN FETCH ui.product WHERE ui.user = :user ORDER BY ui.timestamp DESC")
    List<UserInteraction> findDetailedByUser(@Param("user") User user);

    @Query("SELECT ui FROM UserInteraction ui JOIN FETCH ui.user JOIN FETCH ui.product WHERE ui.timestamp >= :since ORDER BY ui.timestamp ASC")
    List<UserInteraction> findAllRecentWithUserAndProduct(@Param("since") Instant since);

    @Query("SELECT ui FROM UserInteraction ui JOIN FETCH ui.user JOIN FETCH ui.product ORDER BY ui.timestamp ASC")
    List<UserInteraction> findAllDetailedOrderByTimestampAsc();

    @Query("SELECT COUNT(DISTINCT ui.user.id) FROM UserInteraction ui")
    long countDistinctUsers();

    @Query("SELECT DISTINCT ui.product.id FROM UserInteraction ui WHERE ui.user = :user")
    List<Long> findInteractedProductIdsByUser(@Param("user") User user);

    @Query("""
        SELECT ui.product.id, SUM(ui.weight)
        FROM UserInteraction ui
        WHERE ui.user = :user
        GROUP BY ui.product.id
    """)
    List<Object[]> findUserProductWeights(@Param("user") User user);

    @Query("""
        SELECT ui.product.id, SUM(ui.weight)
        FROM UserInteraction ui
        GROUP BY ui.product.id
        ORDER BY SUM(ui.weight) DESC
    """)
    List<Object[]> findTopPopularProducts(Pageable pageable);

    @Query("""
        SELECT ui2.product.id, SUM(ui1.weight * ui2.weight)
        FROM UserInteraction ui1
        JOIN UserInteraction ui2 ON ui1.user.id = ui2.user.id
        WHERE ui1.product.id = :productId AND ui2.product.id <> :productId
        GROUP BY ui2.product.id
        ORDER BY SUM(ui1.weight * ui2.weight) DESC
    """)
    List<Object[]> findCoInteractedProducts(@Param("productId") Long productId, Pageable pageable);

    @Query("""
        SELECT ui2.product.id, SUM(ui1.weight * ui2.weight)
        FROM UserInteraction ui1
        JOIN UserInteraction ui2 ON ui1.user.id = ui2.user.id
        WHERE ui1.product.id IN :productIds AND ui2.product.id NOT IN :productIds
        GROUP BY ui2.product.id
        ORDER BY SUM(ui1.weight * ui2.weight) DESC
    """)
    List<Object[]> findCollaborativeCandidatesForProducts(@Param("productIds") List<Long> productIds, Pageable pageable);
}
