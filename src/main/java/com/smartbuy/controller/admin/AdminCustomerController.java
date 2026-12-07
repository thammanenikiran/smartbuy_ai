package com.smartbuy.controller.admin;

import com.smartbuy.dto.request.CustomerStatusUpdateRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.CustomerAdminResponse;
import com.smartbuy.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/customers")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Customer Management", description = "Customer administration and account status control")
public class AdminCustomerController {

    private final CustomerService customerService;

    public AdminCustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping
    @Operation(summary = "List all customers (Paginated)")
    public ResponseEntity<ApiResponse<Page<CustomerAdminResponse>>> getAllCustomers(
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(customerService.getAllCustomers(pageable)));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update customer account status (Activate / Deactivate)")
    public ResponseEntity<ApiResponse<CustomerAdminResponse>> updateCustomerStatus(
            @PathVariable Long id,
            @Valid @RequestBody CustomerStatusUpdateRequest request) {
        CustomerAdminResponse updated = customerService.updateCustomerStatus(id, request.getActive());
        String msg = Boolean.TRUE.equals(request.getActive()) ? "Customer account activated" : "Customer account deactivated";
        return ResponseEntity.ok(ApiResponse.ok(msg, updated));
    }

    @PostMapping("/activate-pending")
    @Operation(
            summary = "Activate pending customer accounts",
            description = "Enables previously registered inactive CUSTOMER accounts without marking phoneVerified or emailVerified as true."
    )
    public ResponseEntity<ApiResponse<Map<String, Integer>>> activatePendingCustomers(Authentication authentication) {
        String actor = authentication != null ? authentication.getName() : "ADMIN";
        int activatedCount = customerService.activatePendingCustomers(actor);
        return ResponseEntity.ok(ApiResponse.ok(
                "Activated " + activatedCount + " pending customer account(s)",
                Map.of("activatedCount", activatedCount)
        ));
    }
}
