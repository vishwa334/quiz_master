package com.project.quizmasterbackend.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.project.quizmasterbackend.models.Role;

public interface RoleRepository extends JpaRepository<Role, String> {
}
