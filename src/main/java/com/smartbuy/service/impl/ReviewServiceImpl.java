package com.smartbuy.service.impl;

import com.smartbuy.dto.request.ReviewRequest;
import com.smartbuy.dto.response.ReviewResponse;
import com.smartbuy.entity.Product;
import com.smartbuy.entity.Review;
import com.smartbuy.entity.User;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.OrderRepository;
import com.smartbuy.repository.ProductRepository;
import com.smartbuy.repository.ReviewRepository;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.service.ReviewService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class ReviewServiceImpl implements ReviewService {

    private final ReviewRepository reviewRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;

    public ReviewServiceImpl(
            ReviewRepository reviewRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            OrderRepository orderRepository) {
        this.reviewRepository = reviewRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ReviewResponse> getProductReviews(Long productId, Pageable pageable) {
        Product product = productRepository.findByIdAndArchivedFalse(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));

        return reviewRepository.findByProductOrderByCreatedAtDesc(product, pageable)
                .map(ReviewResponse::fromEntity);
    }

    @Override
    @Transactional
    public ReviewResponse addReview(String userEmail, Long productId, ReviewRequest request) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        Product product = productRepository.findByIdAndArchivedFalse(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));

        Review review = reviewRepository.findByProductAndUser(product, user)
                .orElseGet(() -> {
                    Review r = new Review();
                    r.setProduct(product);
                    r.setUser(user);
                    return r;
                });

        review.setRating(request.getRating());
        review.setComment(request.getComment());
        review.setVerifiedPurchase(orderRepository.hasDeliveredOrderForProduct(user, product));
        Review saved = reviewRepository.save(review);

        // Update product aggregate rating
        Double avgRating = reviewRepository.calculateAverageRatingForProduct(product);
        int totalReviews = reviewRepository.countReviewsForProduct(product);
        product.setAverageRating(avgRating != null ? Math.round(avgRating * 10.0) / 10.0 : 0.0);
        product.setReviewCount(totalReviews);
        productRepository.save(product);

        return ReviewResponse.fromEntity(saved);
    }
}
