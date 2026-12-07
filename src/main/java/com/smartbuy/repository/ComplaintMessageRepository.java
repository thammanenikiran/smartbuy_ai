package com.smartbuy.repository;

import com.smartbuy.entity.Complaint;
import com.smartbuy.entity.ComplaintMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ComplaintMessageRepository extends JpaRepository<ComplaintMessage, Long> {

    List<ComplaintMessage> findByComplaintOrderByTimestampAsc(Complaint complaint);
}
