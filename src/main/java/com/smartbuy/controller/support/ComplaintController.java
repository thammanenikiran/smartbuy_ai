package com.smartbuy.controller.support;

import com.smartbuy.dto.request.ComplaintCreateRequest;
import com.smartbuy.dto.request.ComplaintMessageRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.ComplaintResponse;
import com.smartbuy.service.ComplaintService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/complaints")
@Tag(name = "Customer Complaints", description = "Customer Issue Ticketing and Support Dispute APIs")
public class ComplaintController {

    private final ComplaintService complaintService;

    public ComplaintController(ComplaintService complaintService) {
        this.complaintService = complaintService;
    }

    @PostMapping
    @Operation(summary = "File a new customer complaint")
    public ResponseEntity<ApiResponse<ComplaintResponse>> createComplaint(
            Authentication authentication,
            @Valid @RequestBody ComplaintCreateRequest request) {
        ComplaintResponse complaint = complaintService.createComplaint(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Complaint submitted successfully", complaint));
    }

    @GetMapping
    @Operation(summary = "List customer's complaints (Paginated)")
    public ResponseEntity<ApiResponse<Page<ComplaintResponse>>> getUserComplaints(
            Authentication authentication,
            @PageableDefault(size = 10, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(complaintService.getUserComplaints(authentication.getName(), pageable)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "View complaint details and conversation history")
    public ResponseEntity<ApiResponse<ComplaintResponse>> getComplaintById(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(complaintService.getComplaintById(authentication.getName(), id)));
    }

    @PostMapping("/{id}/messages")
    @Operation(summary = "Reply to an open complaint thread")
    public ResponseEntity<ApiResponse<ComplaintResponse>> addMessage(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody ComplaintMessageRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Message added to complaint",
                complaintService.addMessage(authentication.getName(), id, request, "CUSTOMER")
        ));
    }
}
