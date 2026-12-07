package com.smartbuy.service.impl;

import com.smartbuy.dto.request.*;
import com.smartbuy.dto.response.*;
import com.smartbuy.entity.Address;
import com.smartbuy.entity.AuditLog;
import com.smartbuy.entity.CustomerPreference;
import com.smartbuy.entity.SearchHistory;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.AddressRepository;
import com.smartbuy.repository.AuditLogRepository;
import com.smartbuy.repository.CustomerPreferenceRepository;
import com.smartbuy.repository.SearchHistoryRepository;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.security.RefreshTokenService;
import com.smartbuy.service.CustomerService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class CustomerServiceImpl implements CustomerService {

    private final UserRepository userRepository;
    private final AddressRepository addressRepository;
    private final CustomerPreferenceRepository preferenceRepository;
    private final SearchHistoryRepository searchHistoryRepository;
    private final RefreshTokenService refreshTokenService;

    @Autowired(required = false)
    private AuditLogRepository auditLogRepository;

    public CustomerServiceImpl(
            UserRepository userRepository,
            AddressRepository addressRepository,
            CustomerPreferenceRepository preferenceRepository,
            SearchHistoryRepository searchHistoryRepository,
            RefreshTokenService refreshTokenService) {
        this.userRepository = userRepository;
        this.addressRepository = addressRepository;
        this.preferenceRepository = preferenceRepository;
        this.searchHistoryRepository = searchHistoryRepository;
        this.refreshTokenService = refreshTokenService;
    }

    private User getUserByEmail(String email) {
        return userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public UserProfileResponse getUserProfile(String email) {
        return UserProfileResponse.fromEntity(getUserByEmail(email));
    }

    @Override
    @Transactional
    public UserProfileResponse updateUserProfile(String email, UserProfileUpdateRequest request) {
        User user = getUserByEmail(email);

        user.setFullName(request.getFullName().trim());

        if (request.getPhoneNumber() != null && !request.getPhoneNumber().isBlank()) {
            String newPhone = request.getPhoneNumber().trim();
            if (!newPhone.equals(user.getPhoneNumber())) {
                if (userRepository.existsByPhoneNumber(newPhone)) {
                    throw new DuplicateResourceException("Phone number already in use by another account");
                }
                user.setPhoneNumber(newPhone);
                user.setPhoneVerified(false);
            }
        }

        return UserProfileResponse.fromEntity(userRepository.save(user));
    }

    @Override
    @Transactional
    public void deactivateAccount(String email) {
        User user = getUserByEmail(email);
        user.setActive(false);
        userRepository.save(user);
        refreshTokenService.revokeAllUserTokens(user);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AddressResponse> getAddresses(String email) {
        User user = getUserByEmail(email);
        return addressRepository.findByUserOrderByIsDefaultDescCreatedAtDesc(user)
                .stream()
                .map(AddressResponse::fromEntity)
                .toList();
    }

    @Override
    @Transactional
    public AddressResponse createAddress(String email, AddressRequest request) {
        User user = getUserByEmail(email);

        Address address = new Address();
        address.setUser(user);
        address.setRecipientName(request.getRecipientName().trim());
        address.setPhoneNumber(request.getPhoneNumber().trim());
        address.setAddressLine1(request.getAddressLine1().trim());
        address.setAddressLine2(request.getAddressLine2() != null ? request.getAddressLine2().trim() : null);
        address.setCity(request.getCity().trim());
        address.setState(request.getState().trim());
        address.setPostalCode(request.getPostalCode().trim());
        address.setCountry(request.getCountry() != null ? request.getCountry().trim() : "India");
        address.setAddressType(request.getAddressType() != null ? request.getAddressType().toUpperCase(Locale.ROOT) : "HOME");

        if (request.isDefault()) {
            addressRepository.resetDefaultAddressForUser(user);
            address.setDefault(true);
        } else {
            // If it's the user's first address, make it default automatically
            boolean hasAddresses = !addressRepository.findByUserOrderByIsDefaultDescCreatedAtDesc(user).isEmpty();
            address.setDefault(!hasAddresses);
        }

        Address saved = addressRepository.save(address);
        return AddressResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public AddressResponse updateAddress(String email, Long addressId, AddressRequest request) {
        User user = getUserByEmail(email);
        Address address = addressRepository.findByIdAndUser(addressId, user)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found or does not belong to you"));

        address.setRecipientName(request.getRecipientName().trim());
        address.setPhoneNumber(request.getPhoneNumber().trim());
        address.setAddressLine1(request.getAddressLine1().trim());
        address.setAddressLine2(request.getAddressLine2() != null ? request.getAddressLine2().trim() : null);
        address.setCity(request.getCity().trim());
        address.setState(request.getState().trim());
        address.setPostalCode(request.getPostalCode().trim());
        if (request.getCountry() != null) {
            address.setCountry(request.getCountry().trim());
        }
        if (request.getAddressType() != null) {
            address.setAddressType(request.getAddressType().toUpperCase(Locale.ROOT));
        }

        if (request.isDefault() && !address.isDefault()) {
            addressRepository.resetDefaultAddressForUser(user);
            address.setDefault(true);
        }

        Address saved = addressRepository.save(address);
        return AddressResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public void deleteAddress(String email, Long addressId) {
        User user = getUserByEmail(email);
        Address address = addressRepository.findByIdAndUser(addressId, user)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found or does not belong to you"));

        boolean wasDefault = address.isDefault();
        addressRepository.delete(address);

        // If the deleted address was default, designate the next available address as default
        if (wasDefault) {
            List<Address> remaining = addressRepository.findByUserOrderByIsDefaultDescCreatedAtDesc(user);
            if (!remaining.isEmpty()) {
                Address newDefault = remaining.get(0);
                newDefault.setDefault(true);
                addressRepository.save(newDefault);
            }
        }
    }

    @Override
    @Transactional
    public CustomerPreferenceResponse getPreferences(String email) {
        User user = getUserByEmail(email);
        CustomerPreference preference = preferenceRepository.findByUser(user)
                .orElseGet(() -> {
                    CustomerPreference p = new CustomerPreference();
                    p.setUser(user);
                    return preferenceRepository.save(p);
                });

        return CustomerPreferenceResponse.fromEntity(preference);
    }

    @Override
    @Transactional
    public CustomerPreferenceResponse updatePreferences(String email, CustomerPreferenceRequest request) {
        User user = getUserByEmail(email);
        CustomerPreference preference = preferenceRepository.findByUser(user)
                .orElseGet(() -> {
                    CustomerPreference p = new CustomerPreference();
                    p.setUser(user);
                    return p;
                });

        preference.setPreferredCategories(request.getPreferredCategories());
        preference.setPreferredBrands(request.getPreferredBrands());
        preference.setEmailNotifications(request.isEmailNotifications());
        preference.setSmsNotifications(request.isSmsNotifications());
        preference.setPromotionalNotifications(request.isPromotionalNotifications());

        return CustomerPreferenceResponse.fromEntity(preferenceRepository.save(preference));
    }

    @Override
    @Transactional
    public void recordSearch(String email, String query) {
        if (query == null || query.trim().isBlank()) {
            return;
        }
        User user = getUserByEmail(email);
        searchHistoryRepository.save(new SearchHistory(user, query.trim()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getRecentSearches(String email, int limit) {
        User user = getUserByEmail(email);
        return searchHistoryRepository.findByUserOrderBySearchedAtDesc(user, PageRequest.of(0, Math.min(limit, 50)))
                .stream()
                .map(SearchHistory::getQuery)
                .distinct()
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CustomerAdminResponse> getAllCustomers(Pageable pageable) {
        return userRepository.findAll(pageable)
                .map(CustomerAdminResponse::fromEntity);
    }

    @Override
    @Transactional
    public CustomerAdminResponse updateCustomerStatus(Long customerId, boolean active) {
        User user = userRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + customerId));

        user.setActive(active);
        User updated = userRepository.save(user);

        if (!active) {
            refreshTokenService.revokeAllUserTokens(user);
        }

        return CustomerAdminResponse.fromEntity(updated);
    }

    @Override
    @Transactional
    public int activatePendingCustomers(String actorEmail) {
        int activatedCount = userRepository.activatePendingByRole(Role.CUSTOMER);
        if (activatedCount > 0 && auditLogRepository != null) {
            auditLogRepository.save(new AuditLog(
                    actorEmail != null ? actorEmail : "SYSTEM_ADMIN",
                    "CUSTOMERS_PENDING_ACTIVATED",
                    "User",
                    "BULK",
                    "Activated " + activatedCount + " pending customer account(s); phoneVerified/emailVerified preserved"
            ));
        }
        return activatedCount;
    }
}
