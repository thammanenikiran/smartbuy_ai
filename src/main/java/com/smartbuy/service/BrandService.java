package com.smartbuy.service;

import com.smartbuy.dto.request.BrandRequest;
import com.smartbuy.dto.response.BrandResponse;

import java.util.List;

public interface BrandService {

    BrandResponse createBrand(BrandRequest request);

    List<BrandResponse> getAllActiveBrands();

    BrandResponse getBrandById(Long id);
}
