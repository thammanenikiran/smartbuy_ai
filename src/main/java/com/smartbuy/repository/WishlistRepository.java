package com.smartbuy.repository;

import com.smartbuy.entity.Product;
import com.smartbuy.entity.User;
import com.smartbuy.entity.Wishlist;
import com.smartbuy.entity.WishlistItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WishlistRepository extends JpaRepository<Wishlist, Long> {

    Optional<Wishlist> findByUser(User user);
}
