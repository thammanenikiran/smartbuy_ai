package com.smartbuy.repository;

import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository
        extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    Optional<User> findByPhoneNumber(String phoneNumber);

    boolean existsByEmail(String email);

    boolean existsByPhoneNumber(String phoneNumber);

    long countByRole(Role role);

    long countByActiveTrue();

    List<User> findByRoleAndActiveFalse(Role role);

    @Modifying
    @Query("UPDATE User u SET u.active = true WHERE u.role = :role AND u.active = false")
    int activatePendingByRole(@Param("role") Role role);

}