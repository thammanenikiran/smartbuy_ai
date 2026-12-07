package com.smartbuy.service;

import com.smartbuy.dto.request.*;
import com.smartbuy.dto.response.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface CustomerService {

    UserProfileResponse getUserProfile(String email);

    UserProfileResponse updateUserProfile(String email, UserProfileUpdateRequest request);

    void deactivateAccount(String email);

    List<AddressResponse> getAddresses(String email);

    AddressResponse createAddress(String email, AddressRequest request);

    AddressResponse updateAddress(String email, Long addressId, AddressRequest request);

    void deleteAddress(String email, Long addressId);

    CustomerPreferenceResponse getPreferences(String email);

    CustomerPreferenceResponse updatePreferences(String email, CustomerPreferenceRequest request);

    void recordSearch(String email, String query);

    List<String> getRecentSearches(String email, int limit);

    Page<CustomerAdminResponse> getAllCustomers(Pageable pageable);

    CustomerAdminResponse updateCustomerStatus(Long customerId, boolean active);

    int activatePendingCustomers(String actorEmail);
}
