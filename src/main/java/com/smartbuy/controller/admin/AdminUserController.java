package com.smartbuy.controller.admin;

import com.smartbuy.dto.RegisterResponse;
import com.smartbuy.dto.request.AdminCreateRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin User Provisioning", description = "Controlled Administrator Account Management (ADMIN Role Required)")
public class AdminUserController {

    private final AuthService authService;

    public AdminUserController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/admin")
    @Operation(summary = "Create administrator account", description = "Authenticated administrators can provision additional admin accounts")
    public ResponseEntity<ApiResponse<RegisterResponse>> createAdmin(
            Authentication authentication,
            @Valid @RequestBody AdminCreateRequest request) {
        RegisterResponse response = authService.createAdminByAdmin(request, authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Administrator provisioned successfully", response));
    }
}
