package com.smartbuy.repository;

import com.smartbuy.entity.Product;
import com.smartbuy.entity.Wishlist;
import com.smartbuy.entity.WishlistItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WishlistItemRepository extends JpaRepository<WishlistItem, Long> {

    List<WishlistItem> findByWishlistOrderByAddedAtDesc(Wishlist wishlist);

    Optional<WishlistItem> findByWishlistAndProduct(Wishlist wishlist, Product product);

    Optional<WishlistItem> findByIdAndWishlist(Long id, Wishlist wishlist);

    boolean existsByWishlistAndProduct(Wishlist wishlist, Product product);
}
