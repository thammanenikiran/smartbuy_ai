package com.smartbuy.service.impl;

import com.smartbuy.dto.request.ComplaintCreateRequest;
import com.smartbuy.dto.request.ComplaintMessageRequest;
import com.smartbuy.dto.response.ComplaintResponse;
import com.smartbuy.entity.*;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.*;
import com.smartbuy.service.ComplaintService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

@Service
public class ComplaintServiceImpl implements ComplaintService {

    private final ComplaintRepository complaintRepository;
    private final ComplaintMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final AuditLogRepository auditLogRepository;

    public ComplaintServiceImpl(
            ComplaintRepository complaintRepository,
            ComplaintMessageRepository messageRepository,
            UserRepository userRepository,
            OrderRepository orderRepository,
            AuditLogRepository auditLogRepository) {
        this.complaintRepository = complaintRepository;
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.auditLogRepository = auditLogRepository;
    }

    private User getUserByEmail(String email) {
        return userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    @Override
    @Transactional
    public ComplaintResponse createComplaint(String userEmail, ComplaintCreateRequest request) {
        User user = getUserByEmail(userEmail);

        Order order = null;
        if (request.getOrderId() != null) {
            order = orderRepository.findByIdAndUser(request.getOrderId(), user)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found or does not belong to you"));
        }

        String refNumber = "CMP-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();

        Complaint complaint = new Complaint();
        complaint.setReferenceNumber(refNumber);
        complaint.setUser(user);
        complaint.setOrder(order);
        complaint.setCategory(request.getCategory().toUpperCase(Locale.ROOT));
        complaint.setPriority(request.getPriority() != null ? request.getPriority().toUpperCase(Locale.ROOT) : "MEDIUM");
        complaint.setTitle(request.getTitle().trim());
        complaint.setDescription(request.getDescription().trim());
        complaint.setStatus(Complaint.ComplaintStatus.OPEN);

        Complaint saved = complaintRepository.save(complaint);

        // Add initial message
        ComplaintMessage initialMsg = new ComplaintMessage(
                saved,
                user.getEmail(),
                "CUSTOMER",
                request.getDescription().trim()
        );
        messageRepository.save(initialMsg);
        saved.getMessages().add(initialMsg);

        auditLogRepository.save(new AuditLog(
                user.getEmail(),
                "COMPLAINT_CREATED",
                "Complaint",
                refNumber,
                "Complaint filed for category: " + complaint.getCategory()
        ));

        return ComplaintResponse.fromEntity(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ComplaintResponse> getUserComplaints(String userEmail, Pageable pageable) {
        User user = getUserByEmail(userEmail);
        return complaintRepository.findByUserOrderByCreatedAtDesc(user, pageable)
                .map(ComplaintResponse::fromEntity);
    }

    @Override
    @Transactional(readOnly = true)
    public ComplaintResponse getComplaintById(String userEmail, Long complaintId) {
        User user = getUserByEmail(userEmail);
        Complaint complaint;
        if (user.getRole() == Role.ADMIN) {
            complaint = complaintRepository.findById(complaintId)
                    .orElseThrow(() -> new ResourceNotFoundException("Complaint not found with ID: " + complaintId));
        } else {
            complaint = complaintRepository.findByIdAndUser(complaintId, user)
                    .orElseThrow(() -> new ResourceNotFoundException("Complaint not found or does not belong to you"));
        }
        return ComplaintResponse.fromEntity(complaint);
    }

    @Override
    @Transactional
    public ComplaintResponse addMessage(String userEmail, Long complaintId, ComplaintMessageRequest request, String role) {
        Complaint complaint;
        if ("ADMIN".equalsIgnoreCase(role)) {
            complaint = complaintRepository.findById(complaintId)
                    .orElseThrow(() -> new ResourceNotFoundException("Complaint not found with ID: " + complaintId));
        } else {
            User user = getUserByEmail(userEmail);
            complaint = complaintRepository.findByIdAndUser(complaintId, user)
                    .orElseThrow(() -> new ResourceNotFoundException("Complaint not found or does not belong to you"));
        }

        ComplaintMessage message = new ComplaintMessage(
                complaint,
                userEmail,
                role,
                request.getMessage().trim()
        );
        messageRepository.save(message);
        complaint.getMessages().add(message);

        // Update status based on sender
        if ("ADMIN".equalsIgnoreCase(role)) {
            complaint.setStatus(Complaint.ComplaintStatus.WAITING_FOR_CUSTOMER);
        } else {
            if (complaint.getStatus() == Complaint.ComplaintStatus.WAITING_FOR_CUSTOMER) {
                complaint.setStatus(Complaint.ComplaintStatus.IN_PROGRESS);
            }
        }

        return ComplaintResponse.fromEntity(complaintRepository.save(complaint));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ComplaintResponse> getAllComplaints(Complaint.ComplaintStatus status, Pageable pageable) {
        if (status != null) {
            return complaintRepository.findByStatus(status, pageable)
                    .map(ComplaintResponse::fromEntity);
        }
        return complaintRepository.findAll(pageable)
                .map(ComplaintResponse::fromEntity);
    }

    @Override
    @Transactional
    public ComplaintResponse updateStatus(Long complaintId, Complaint.ComplaintStatus status, String adminEmail) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint not found with ID: " + complaintId));

        complaint.setStatus(status);
        Complaint updated = complaintRepository.save(complaint);

        auditLogRepository.save(new AuditLog(
                adminEmail,
                "COMPLAINT_STATUS_UPDATED",
                "Complaint",
                complaint.getReferenceNumber(),
                "Status changed to " + status
        ));

        return ComplaintResponse.fromEntity(updated);
    }
}
