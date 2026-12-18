package com.project.quizmasterbackend.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.project.quizmasterbackend.models.User;

public interface UserRepository extends JpaRepository<User, Long> {
    User findByUsername(String username);
    boolean existsByRoles_RoleName(String roleName);
}
