package com.project.quizmasterbackend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.project.quizmasterbackend.models.User;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {
    User findByUsername(String username);
    boolean existsByUsername(String username);
    boolean existsByRoles_RoleName(String roleName);

    /** Case-insensitive; backed by the unique index on lower(email). */
    @Query("select u from User u where lower(u.email) = lower(:email)")
    User findByEmail(@Param("email") String email);

    /** The given usernames that already exist (exact match, uses the unique index). */
    @Query("select u.username from User u where u.username in :names")
    java.util.List<String> findExistingUsernames(@Param("names") java.util.Collection<String> names);

    /** Users whose lower-case email is among the given lower-case values (bulk import); roles are loaded with them. */
    @Query("select u from User u where lower(u.email) in :emails")
    java.util.List<User> findByEmailIn(@Param("emails") java.util.Collection<String> emails);

    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email)")
    boolean existsByEmail(@Param("email") String email);

    /** Active platform admins that have an email address (they receive the contact-form messages). */
    @Query("select distinct u from User u join u.roles r where r.roleName = 'ADMIN' and u.isActive = true and u.email is not null order by u.userId")
    java.util.List<User> findActiveAdmins();
}
