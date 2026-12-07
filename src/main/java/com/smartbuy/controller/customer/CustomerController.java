package com.smartbuy.controller.customer;

import com.smartbuy.dto.request.AddressRequest;
import com.smartbuy.dto.request.CustomerPreferenceRequest;
import com.smartbuy.dto.request.UserProfileUpdateRequest;
import com.smartbuy.dto.response.AddressResponse;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.CustomerPreferenceResponse;
import com.smartbuy.dto.response.UserProfileResponse;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/customers/me")
@Tag(name = "Customer Management", description = "Customer profile, delivery addresses, preferences, and privacy controls")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping
    @Operation(summary = "Get current customer profile")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getProfile(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.ok(customerService.getUserProfile(auth.getName())));
    }

    @PutMapping
    @Operation(summary = "Update current customer profile")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateProfile(
            Authentication auth,
            @Valid @RequestBody UserProfileUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Profile updated successfully", customerService.updateUserProfile(auth.getName(), request)));
    }

    @PostMapping("/deactivate")
    @Operation(summary = "Deactivate account", description = "Self-service account deactivation and session revocation")
    public ResponseEntity<ApiResponse<Void>> deactivateAccount(Authentication auth) {
        customerService.deactivateAccount(auth.getName());
        return ResponseEntity.ok(ApiResponse.ok("Account deactivated successfully. All active sessions revoked.", null));
    }

    @GetMapping("/addresses")
    @Operation(summary = "List customer delivery addresses")
    public ResponseEntity<ApiResponse<List<AddressResponse>>> getAddresses(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.ok(customerService.getAddresses(auth.getName())));
    }

    @PostMapping("/addresses")
    @Operation(summary = "Add a new delivery address")
    public ResponseEntity<ApiResponse<AddressResponse>> addAddress(
            Authentication auth,
            @Valid @RequestBody AddressRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Address added successfully", customerService.createAddress(auth.getName(), request)));
    }

    @PutMapping("/addresses/{id}")
    @Operation(summary = "Update a delivery address")
    public ResponseEntity<ApiResponse<AddressResponse>> updateAddress(
            Authentication auth,
            @PathVariable Long id,
            @Valid @RequestBody AddressRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Address updated successfully", customerService.updateAddress(auth.getName(), id, request)));
    }

    @DeleteMapping("/addresses/{id}")
    @Operation(summary = "Delete a delivery address")
    public ResponseEntity<ApiResponse<Void>> deleteAddress(
            Authentication auth,
            @PathVariable Long id) {
        customerService.deleteAddress(auth.getName(), id);
        return ResponseEntity.ok(ApiResponse.ok("Address deleted successfully", null));
    }

    @GetMapping("/preferences")
    @Operation(summary = "Get customer shopping & notification preferences")
    public ResponseEntity<ApiResponse<CustomerPreferenceResponse>> getPreferences(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.ok(customerService.getPreferences(auth.getName())));
    }

    @PutMapping("/preferences")
    @Operation(summary = "Update customer shopping & notification preferences")
    public ResponseEntity<ApiResponse<CustomerPreferenceResponse>> updatePreferences(
            Authentication auth,
            @RequestBody CustomerPreferenceRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Preferences updated successfully", customerService.updatePreferences(auth.getName(), request)));
    }

    @GetMapping("/history/search")
    @Operation(summary = "Get customer recent search queries")
    public ResponseEntity<ApiResponse<List<String>>> getSearchHistory(
            Authentication auth,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(ApiResponse.ok(customerService.getRecentSearches(auth.getName(), limit)));
    }

    @PostMapping("/history/search")
    @Operation(summary = "Record customer search query")
    public ResponseEntity<ApiResponse<Void>> recordSearch(
            Authentication auth,
            @RequestBody Map<String, String> body) {
        String query = body != null ? body.get("query") : null;
        if (query == null || query.isBlank()) {
            throw new InvalidOperationException("Search query is required");
        }
        customerService.recordSearch(auth.getName(), query);
        return ResponseEntity.ok(ApiResponse.ok("Search recorded", null));
    }
}
