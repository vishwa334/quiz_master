package com.project.quizmasterbackend.repository;


import org.springframework.data.jpa.repository.JpaRepository;

import com.project.quizmasterbackend.models.Category;

public interface CategoryRepository extends JpaRepository<Category, Long> {
}
