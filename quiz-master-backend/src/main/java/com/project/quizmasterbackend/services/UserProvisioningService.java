package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.TempPasswordGenerator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

/** The one place that creates user accounts (register, college application, admin-created colleges and members). */
@Service
public class UserProvisioningService {

    /** A freshly created account and, for admin-created accounts, the temporary password to show once. */
    public record Created(User user, String temporaryPassword) {
    }

    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;

    public UserProvisioningService(UserRepository users, RoleRepository roles, PasswordEncoder encoder) {
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
    }

    /** A normal account with the password chosen by the person (every account gets the USER role). */
    @Transactional
    public User createWithPassword(String firstName, String lastName, String email, String username,
                                   String phoneNumber, String rawPassword) {
        return create(firstName, lastName, email, username, phoneNumber, rawPassword, false);
    }

    /** An admin-created account: random temporary password, must be changed at first login. */
    @Transactional
    public Created createWithTemporaryPassword(String firstName, String lastName, String email, String username) {
        String temporary = TempPasswordGenerator.generate();
        return new Created(create(firstName, lastName, email, username, null, temporary, true), temporary);
    }

    /** Hashes a password (BCrypt is slow on purpose, so the bulk import hashes many passwords in parallel before saving). */
    public String encode(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    /**
     * An admin-created account whose temporary password was already hashed with {@link #encode}: must change it at the
     * first login. Used by the bulk import; behaves like {@link #createWithTemporaryPassword} otherwise.
     */
    @Transactional
    public User createWithEncodedTemporaryPassword(String firstName, String lastName, String email, String username,
                                                   String phoneNumber, String encodedPassword) {
        return persist(firstName, lastName, email, username, phoneNumber, encodedPassword, true);
    }

    @Transactional(readOnly = true)
    public User findByEmail(String email) {
        return users.findByEmail(email.trim());
    }

    private User create(String firstName, String lastName, String email, String username, String phoneNumber,
                        String rawPassword, boolean mustChange) {
        return persist(firstName, lastName, email, username, phoneNumber, encoder.encode(rawPassword), mustChange);
    }

    private User persist(String firstName, String lastName, String email, String username, String phoneNumber,
                         String encodedPassword, boolean mustChange) {
        if (users.existsByUsername(username)) {
            throw new ConflictException("Username is already taken");
        }
        String cleanEmail = email.trim();
        if (users.existsByEmail(cleanEmail)) {
            throw new ConflictException("Email is already registered");
        }
        Role userRole = roles.findById("USER").orElseThrow(() -> new IllegalStateException("USER role missing"));
        Set<Role> userRoles = new HashSet<>();
        userRoles.add(userRole);
        // Built field by field: id, roles and status can never come from a request.
        User user = new User();
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setUsername(username);
        user.setEmail(cleanEmail);
        user.setPhoneNumber(phoneNumber);
        user.setActive(true);
        user.setMustChangePassword(mustChange);
        user.setRoles(userRoles);
        user.setPassword(encodedPassword);
        return users.save(user);
    }
}
