package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.DepartmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Every query that serves a request includes organisation_id. */
public interface DepartmentRepository extends JpaRepository<Department, Long>, JpaSpecificationExecutor<Department> {
    Optional<Department> findByIdAndOrganisationId(Long id, Long organisationId);

    /** Every department of the college, any status (bulk import resolves names against it). */
    List<Department> findByOrganisationId(Long organisationId);

    List<Department> findByIdInAndOrganisationId(Collection<Long> ids, Long organisationId);

    Optional<Department> findByJoinCodeAndStatus(String joinCode, DepartmentStatus status);

    boolean existsByJoinCode(String joinCode);

    boolean existsByOrganisationIdAndNameIgnoreCase(Long organisationId, String name);

    boolean existsByOrganisationIdAndNameIgnoreCaseAndIdNot(Long organisationId, String name, Long id);

    long countByOrganisationIdAndStatus(Long organisationId, DepartmentStatus status);
}
