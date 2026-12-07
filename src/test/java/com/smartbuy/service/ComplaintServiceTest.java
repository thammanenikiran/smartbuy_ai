package com.smartbuy.service;

import com.smartbuy.dto.request.ComplaintCreateRequest;
import com.smartbuy.dto.request.ComplaintMessageRequest;
import com.smartbuy.dto.response.ComplaintResponse;
import com.smartbuy.entity.Complaint;
import com.smartbuy.entity.User;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.*;
import com.smartbuy.service.impl.ComplaintServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ComplaintServiceTest {

    @Mock
    private ComplaintRepository complaintRepository;

    @Mock
    private ComplaintMessageRepository messageRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    private ComplaintService complaintService;
    private User testUser;

    @BeforeEach
    void setUp() {
        complaintService = new ComplaintServiceImpl(
                complaintRepository,
                messageRepository,
                userRepository,
                orderRepository,
                auditLogRepository
        );

        testUser = new User();
        testUser.setEmail("complaint-user@smartbuy.ai");
        testUser.setFullName("Complaint Tester");
        testUser.setActive(true);
    }

    @Test
    @DisplayName("Create complaint assigns unique reference number and status OPEN")
    void testCreateComplaintSuccess() {
        when(userRepository.findByEmail("complaint-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(complaintRepository.save(any(Complaint.class))).thenAnswer(i -> {
            Complaint c = i.getArgument(0);
            return c;
        });

        ComplaintCreateRequest request = new ComplaintCreateRequest();
        request.setCategory("ORDER_ISSUE");
        request.setTitle("Wrong item delivered");
        request.setDescription("I received a blue phone instead of a black one.");

        ComplaintResponse response = complaintService.createComplaint("complaint-user@smartbuy.ai", request);

        assertNotNull(response);
        assertTrue(response.referenceNumber().startsWith("CMP-"));
        assertEquals("OPEN", response.status());
        assertEquals("Wrong item delivered", response.title());
        verify(auditLogRepository).save(any());
    }

    @Test
    @DisplayName("Customer cannot post message to another customer's complaint")
    void testCustomerCannotReplyToOthersComplaint() {
        when(userRepository.findByEmail("complaint-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(complaintRepository.findByIdAndUser(99L, testUser)).thenReturn(Optional.empty());

        ComplaintMessageRequest msgReq = new ComplaintMessageRequest();
        msgReq.setMessage("Unauthorized access attempt");

        assertThrows(ResourceNotFoundException.class,
                () -> complaintService.addMessage("complaint-user@smartbuy.ai", 99L, msgReq, "CUSTOMER"));
    }
}
