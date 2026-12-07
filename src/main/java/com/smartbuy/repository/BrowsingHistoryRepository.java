package com.smartbuy.repository;

import com.smartbuy.entity.BrowsingHistory;
import com.smartbuy.entity.Product;
import com.smartbuy.entity.User;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BrowsingHistoryRepository extends JpaRepository<BrowsingHistory, Long> {

    @Query("SELECT b.product FROM BrowsingHistory b WHERE b.user = :user ORDER BY b.viewedAt DESC")
    List<Product> findRecentlyViewedProducts(@Param("user") User user, Pageable pageable);
}
