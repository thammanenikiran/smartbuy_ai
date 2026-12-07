package com.smartbuy.service.impl;

import com.smartbuy.dto.response.WishlistItemResponse;
import com.smartbuy.entity.Product;
import com.smartbuy.entity.User;
import com.smartbuy.entity.Wishlist;
import com.smartbuy.entity.WishlistItem;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.recommendation.service.InteractionTrackingService;
import com.smartbuy.repository.ProductRepository;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.repository.WishlistItemRepository;
import com.smartbuy.repository.WishlistRepository;
import com.smartbuy.service.WishlistService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class WishlistServiceImpl implements WishlistService {

    private final WishlistRepository wishlistRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private InteractionTrackingService interactionTrackingService;

    public WishlistServiceImpl(
            WishlistRepository wishlistRepository,
            WishlistItemRepository wishlistItemRepository,
            ProductRepository productRepository,
            UserRepository userRepository) {
        this.wishlistRepository = wishlistRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
    }

    private Wishlist getOrCreateWishlist(User user) {
        return wishlistRepository.findByUser(user)
                .orElseGet(() -> wishlistRepository.save(new Wishlist(user)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<WishlistItemResponse> getWishlist(String userEmail) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        return wishlistRepository.findByUser(user)
                .map(wishlist -> wishlistItemRepository.findByWishlistOrderByAddedAtDesc(wishlist)
                        .stream()
                        .map(WishlistItemResponse::fromEntity)
                        .toList())
                .orElse(List.of());
    }

    @Override
    @Transactional
    public WishlistItemResponse addToWishlist(String userEmail, Long productId) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        Product product = productRepository.findByIdAndArchivedFalse(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));

        Wishlist wishlist = getOrCreateWishlist(user);

        if (wishlistItemRepository.existsByWishlistAndProduct(wishlist, product)) {
            throw new DuplicateResourceException("Product is already in your wishlist");
        }

        WishlistItem item = new WishlistItem(wishlist, product);
        WishlistItem saved = wishlistItemRepository.save(item);
        if (interactionTrackingService != null) {
            interactionTrackingService.recordWishlistAdd(user, product);
        }
        return WishlistItemResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public void removeFromWishlist(String userEmail, Long itemId) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        Wishlist wishlist = getOrCreateWishlist(user);

        WishlistItem item = wishlistItemRepository.findByIdAndWishlist(itemId, wishlist)
                .orElseThrow(() -> new ResourceNotFoundException("Wishlist item not found or does not belong to you"));

        wishlistItemRepository.delete(item);
    }
}
