package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.CreatorSlugHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CreatorSlugHistoryRepository extends JpaRepository<CreatorSlugHistory, String> {
}
