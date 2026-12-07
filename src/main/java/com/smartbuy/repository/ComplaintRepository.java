package com.smartbuy.repository;

import com.smartbuy.entity.Complaint;
import com.smartbuy.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ComplaintRepository extends JpaRepository<Complaint, Long> {

    Page<Complaint> findByUserOrderByCreatedAtDesc(User user, Pageable pageable);

    Optional<Complaint> findByIdAndUser(Long id, User user);

    Optional<Complaint> findByReferenceNumber(String referenceNumber);

    Page<Complaint> findByStatus(Complaint.ComplaintStatus status, Pageable pageable);

    @Query("SELECT COUNT(c) FROM Complaint c WHERE c.status = 'OPEN'")
    long countOpenComplaints();
}
