package com.smartbuy.controller.admin;

import com.smartbuy.dto.request.ComplaintMessageRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.ComplaintResponse;
import com.smartbuy.entity.Complaint;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.service.ComplaintService;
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
@RequestMapping("/api/admin/complaints")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Complaint Management", description = "Administrator Complaint Triage and Response APIs")
public class AdminComplaintController {

    private final ComplaintService complaintService;

    public AdminComplaintController(ComplaintService complaintService) {
        this.complaintService = complaintService;
    }

    @GetMapping
    @Operation(summary = "List complaints with optional status filter")
    public ResponseEntity<ApiResponse<Page<ComplaintResponse>>> getAllComplaints(
            @RequestParam(required = false) Complaint.ComplaintStatus status,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(complaintService.getAllComplaints(status, pageable)));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update complaint status (IN_PROGRESS, WAITING_FOR_CUSTOMER, RESOLVED, CLOSED)")
    public ResponseEntity<ApiResponse<ComplaintResponse>> updateStatus(
            @PathVariable Long id,
            Authentication authentication,
            @RequestBody Map<String, String> body) {
        if (body == null || body.get("status") == null || body.get("status").isBlank()) {
            throw new InvalidOperationException("Complaint status is required");
        }
        Complaint.ComplaintStatus status;
        try {
            status = Complaint.ComplaintStatus.valueOf(body.get("status").trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new InvalidOperationException("Invalid complaint status: " + body.get("status"));
        }
        return ResponseEntity.ok(ApiResponse.ok(
                "Complaint status updated",
                complaintService.updateStatus(id, status, authentication.getName())
        ));
    }

    @PostMapping("/{id}/messages")
    @Operation(summary = "Admin respond to customer complaint")
    public ResponseEntity<ApiResponse<ComplaintResponse>> replyToComplaint(
            @PathVariable Long id,
            Authentication authentication,
            @Valid @RequestBody ComplaintMessageRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Admin response recorded",
                complaintService.addMessage(authentication.getName(), id, request, "ADMIN")
        ));
    }
}
