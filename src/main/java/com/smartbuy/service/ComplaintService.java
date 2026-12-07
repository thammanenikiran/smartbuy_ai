package com.smartbuy.service;

import com.smartbuy.dto.request.ComplaintCreateRequest;
import com.smartbuy.dto.request.ComplaintMessageRequest;
import com.smartbuy.dto.response.ComplaintResponse;
import com.smartbuy.entity.Complaint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ComplaintService {

    ComplaintResponse createComplaint(String userEmail, ComplaintCreateRequest request);

    Page<ComplaintResponse> getUserComplaints(String userEmail, Pageable pageable);

    ComplaintResponse getComplaintById(String userEmail, Long complaintId);

    ComplaintResponse addMessage(String userEmail, Long complaintId, ComplaintMessageRequest request, String role);

    Page<ComplaintResponse> getAllComplaints(Complaint.ComplaintStatus status, Pageable pageable);

    ComplaintResponse updateStatus(Long complaintId, Complaint.ComplaintStatus status, String adminEmail);
}
