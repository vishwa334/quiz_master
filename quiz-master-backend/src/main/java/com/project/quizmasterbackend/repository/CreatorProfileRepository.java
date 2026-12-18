package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.CreatorProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CreatorProfileRepository extends JpaRepository<CreatorProfile, Long> {
}
