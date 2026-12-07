package com.smartbuy.service;

import com.smartbuy.dto.request.AddressRequest;
import com.smartbuy.dto.response.AddressResponse;
import com.smartbuy.dto.response.UserProfileResponse;
import com.smartbuy.entity.Address;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.AddressRepository;
import com.smartbuy.repository.CustomerPreferenceRepository;
import com.smartbuy.repository.SearchHistoryRepository;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.security.RefreshTokenService;
import com.smartbuy.service.impl.CustomerServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private AddressRepository addressRepository;

    @Mock
    private CustomerPreferenceRepository preferenceRepository;

    @Mock
    private SearchHistoryRepository searchHistoryRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    private CustomerService customerService;
    private User testUser;

    @BeforeEach
    void setUp() {
        customerService = new CustomerServiceImpl(
                userRepository,
                addressRepository,
                preferenceRepository,
                searchHistoryRepository,
                refreshTokenService
        );

        testUser = new User();
        testUser.setEmail("test@smartbuy.ai");
        testUser.setFullName("Test Customer");
        testUser.setPhoneNumber("9876543210");
        testUser.setRole(Role.CUSTOMER);
        testUser.setActive(true);
    }

    @Test
    @DisplayName("Get user profile returns correct user details")
    void testGetUserProfile() {
        when(userRepository.findByEmail("test@smartbuy.ai")).thenReturn(Optional.of(testUser));

        UserProfileResponse profile = customerService.getUserProfile("test@smartbuy.ai");

        assertNotNull(profile);
        assertEquals("test@smartbuy.ai", profile.email());
        assertEquals("Test Customer", profile.fullName());
    }

    @Test
    @DisplayName("Create first address automatically sets it as default")
    void testCreateFirstAddressSetsDefault() {
        AddressRequest request = new AddressRequest();
        request.setRecipientName("Test Recipient");
        request.setPhoneNumber("9876543210");
        request.setAddressLine1("123 Tech Street");
        request.setCity("Bengaluru");
        request.setState("Karnataka");
        request.setPostalCode("560001");
        request.setDefault(false);

        when(userRepository.findByEmail("test@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(addressRepository.findByUserOrderByIsDefaultDescCreatedAtDesc(testUser))
                .thenReturn(Collections.emptyList());
        when(addressRepository.save(any(Address.class))).thenAnswer(i -> {
            Address a = i.getArgument(0);
            return a;
        });

        AddressResponse response = customerService.createAddress("test@smartbuy.ai", request);

        assertNotNull(response);
        assertTrue(response.isDefault(), "First address should be default automatically");
    }

    @Test
    @DisplayName("Deleting another customer's address throws ResourceNotFoundException")
    void testDeleteAddressBelongingToAnotherUserThrows() {
        when(userRepository.findByEmail("test@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(addressRepository.findByIdAndUser(99L, testUser)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> customerService.deleteAddress("test@smartbuy.ai", 99L));
    }
}
