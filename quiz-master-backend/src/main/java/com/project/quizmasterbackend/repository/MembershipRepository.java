package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Fetch joins load organisation, user and departments in one query: no N+1. */
public interface MembershipRepository extends JpaRepository<Membership, Long>, JpaSpecificationExecutor<Membership> {

    /** All memberships of a user in one organisation (any status), with organisation and departments. */
    @Query("select distinct m from Membership m join fetch m.organisation left join fetch m.departments "
            + "where m.user.userId = :userId and m.organisation.id = :orgId")
    List<Membership> findOfUserInOrganisation(@Param("userId") long userId, @Param("orgId") long orgId);

    /** All memberships of a user, with organisation and departments (login, /api/me). */
    @Query("select distinct m from Membership m join fetch m.organisation left join fetch m.departments "
            + "where m.user.userId = :userId order by m.id")
    List<Membership> findAllOfUser(@Param("userId") long userId);

    /** One membership of the given organisation, with user, organisation and departments; empty if it belongs elsewhere. */
    @Query("select m from Membership m join fetch m.user join fetch m.organisation left join fetch m.departments "
            + "where m.id = :id and m.organisation.id = :orgId")
    Optional<Membership> findDetailed(@Param("id") long id, @Param("orgId") long orgId);

    boolean existsByUser_UserIdAndOrganisation_IdAndRole(long userId, long orgId, MembershipRole role);

    @Query("select count(m) > 0 from Membership m where m.organisation.id = :orgId and lower(m.registrationNo) = lower(:regNo)")
    boolean existsRegistrationNo(@Param("orgId") long orgId, @Param("regNo") String regNo);

    long countByOrganisation_IdAndRoleAndStatus(long orgId, MembershipRole role, MembershipStatus status);

    List<Membership> findByOrganisation_IdAndRoleAndStatus(long orgId, MembershipRole role, MembershipStatus status);

    /** (membershipId, departmentId, departmentName) rows for a page of memberships. */
    @Query("select m.id, d.id, d.name from Membership m join m.departments d where m.id in :ids order by d.name")
    List<Object[]> findDepartmentLinks(@Param("ids") Collection<Long> ids);
}
