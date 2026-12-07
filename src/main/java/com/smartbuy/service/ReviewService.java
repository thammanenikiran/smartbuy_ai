package com.smartbuy.service;

import com.smartbuy.dto.request.ReviewRequest;
import com.smartbuy.dto.response.ReviewResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ReviewService {

    Page<ReviewResponse> getProductReviews(Long productId, Pageable pageable);

    ReviewResponse addReview(String userEmail, Long productId, ReviewRequest request);
}
