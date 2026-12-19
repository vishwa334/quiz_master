package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.AttemptEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AttemptEventRepository extends JpaRepository<AttemptEvent, Long> {

    List<AttemptEvent> findByAttemptIdOrderByIdAsc(Long attemptId);

    /** [type, count] of the stored events of one attempt. */
    @Query("select e.type, count(e) from AttemptEvent e where e.attemptId = :attemptId group by e.type")
    List<Object[]> countsByType(@Param("attemptId") Long attemptId);
}
