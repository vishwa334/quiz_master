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

    /** The memberships among the ids that belong to the organisation, with their users (bulk actions). */
    @Query("select m from Membership m join fetch m.user where m.id in :ids and m.organisation.id = :orgId")
    List<Membership> findForBulk(@Param("ids") Collection<Long> ids, @Param("orgId") long orgId);

    /** (userId, role) pairs of the given users in one organisation, any status (bulk import: roles already held). */
    @Query("select m.user.userId, m.role from Membership m where m.organisation.id = :orgId and m.user.userId in :userIds")
    List<Object[]> findRolesOfUsers(@Param("orgId") long orgId, @Param("userIds") Collection<Long> userIds);

    /** Lower-case registration numbers of the college among the given lower-case values (bulk import). */
    @Query("select lower(m.registrationNo) from Membership m where m.organisation.id = :orgId and lower(m.registrationNo) in :values")
    List<String> findRegistrationNos(@Param("orgId") long orgId, @Param("values") Collection<String> values);

    boolean existsByUser_UserIdAndOrganisation_IdAndRole(long userId, long orgId, MembershipRole role);

    /** The membership of the user with this role in the organisation, if any (any status). */
    Optional<Membership> findByUser_UserIdAndOrganisation_IdAndRole(long userId, long orgId, MembershipRole role);

    /** True when the user has a membership (any status) in an organisation other than this one. */
    boolean existsByUser_UserIdAndOrganisation_IdNot(long userId, long orgId);

    /** Same registration number (case-insensitive) held by a different membership of the college. */
    @Query("select count(m) > 0 from Membership m where m.organisation.id = :orgId and lower(m.registrationNo) = lower(:regNo) and m.id <> :excludeId")
    boolean existsRegistrationNoExcept(@Param("orgId") long orgId, @Param("regNo") String regNo, @Param("excludeId") long excludeId);

    /** True when the user already owns (or owned) a creator workspace, whatever its status. */
    boolean existsByUser_UserIdAndRole(long userId, MembershipRole role);

    /** Organisation ids of the user's creator workspace (zero or one). */
    @Query("select m.organisation.id from Membership m where m.user.userId = :userId and m.role = com.project.quizmasterbackend.models.MembershipRole.CREATOR")
    List<Long> findCreatorOrganisationIds(@Param("userId") long userId);

    /** The CREATOR memberships of the given organisations, with their owners (admin creator list). */
    @Query("select m from Membership m join fetch m.user where m.role = com.project.quizmasterbackend.models.MembershipRole.CREATOR "
            + "and m.organisation.id in :orgIds")
    List<Membership> findCreatorOwners(@Param("orgIds") Collection<Long> orgIds);

    @Query("select count(m) > 0 from Membership m where m.organisation.id = :orgId and lower(m.registrationNo) = lower(:regNo)")
    boolean existsRegistrationNo(@Param("orgId") long orgId, @Param("regNo") String regNo);

    long countByOrganisation_IdAndRoleAndStatus(long orgId, MembershipRole role, MembershipStatus status);

    List<Membership> findByOrganisation_IdAndRoleAndStatus(long orgId, MembershipRole role, MembershipStatus status);

    /** ACTIVE student memberships of the college among the given users, with their departments (quiz assignment checks). */
    @Query("select distinct m from Membership m join fetch m.user left join fetch m.departments where m.organisation.id = :orgId "
            + "and m.role = com.project.quizmasterbackend.models.MembershipRole.STUDENT "
            + "and m.status = com.project.quizmasterbackend.models.MembershipStatus.ACTIVE and m.user.userId in :userIds")
    List<Membership> findActiveStudents(@Param("orgId") long orgId, @Param("userIds") Collection<Long> userIds);

    /** [userId, registrationNo] of the college's students among the given users (staff lists of attempts). */
    @Query("select m.user.userId, m.registrationNo from Membership m where m.organisation.id = :orgId "
            + "and m.role = com.project.quizmasterbackend.models.MembershipRole.STUDENT and m.user.userId in :userIds")
    List<Object[]> registrationNosOf(@Param("orgId") long orgId, @Param("userIds") Collection<Long> userIds);

    /** Active students of one department after the given user id, in user id order (email batches; one page at a time). */
    @Query("select distinct u from Membership m join m.user u join m.departments d where d.id = :deptId and m.organisation.id = :orgId "
            + "and m.role = com.project.quizmasterbackend.models.MembershipRole.STUDENT "
            + "and m.status = com.project.quizmasterbackend.models.MembershipStatus.ACTIVE and u.isActive = true and u.userId > :after order by u.userId")
    List<com.project.quizmasterbackend.models.User> findActiveStudentsOfDepartment(@Param("deptId") long deptId, @Param("orgId") long orgId,
                                                                                   @Param("after") long after, org.springframework.data.domain.Pageable page);

    /** Per department: [departmentId, number of active students], for the given departments. */
    @Query("select d.id, count(distinct m.id) from Membership m join m.departments d where d.id in :ids "
            + "and m.role = com.project.quizmasterbackend.models.MembershipRole.STUDENT "
            + "and m.status = com.project.quizmasterbackend.models.MembershipStatus.ACTIVE group by d.id")
    List<Object[]> countActiveStudentsByDepartment(@Param("ids") Collection<Long> ids);

    /** (membershipId, departmentId, departmentName) rows for a page of memberships. */
    @Query("select m.id, d.id, d.name from Membership m join m.departments d where m.id in :ids order by d.name")
    List<Object[]> findDepartmentLinks(@Param("ids") Collection<Long> ids);
}
