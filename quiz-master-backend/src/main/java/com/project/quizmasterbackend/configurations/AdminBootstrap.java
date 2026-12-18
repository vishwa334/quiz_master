package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

/** Creates the first platform admin from environment variables, once, if no admin exists. */
@Component
public class AdminBootstrap {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String password;
    private final String email;

    public AdminBootstrap(UserRepository userRepository, RoleRepository roleRepository, PasswordEncoder passwordEncoder,
                          @Value("${app.bootstrap.admin-username:}") String username,
                          @Value("${app.bootstrap.admin-password:}") String password,
                          @Value("${app.bootstrap.admin-email:}") String email) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.username = username;
        this.password = password;
        this.email = email == null ? "" : email.trim();
    }

    @Transactional
    public void run() {
        if (username.isBlank() || password.isBlank()) return;
        if (userRepository.existsByRoles_RoleName("ADMIN")) return;
        if (password.length() < 12) {
            log.warn("ADMIN_PASSWORD must be at least 12 characters; first admin not created");
            return;
        }
        if (userRepository.findByUsername(username) != null) {
            log.warn("ADMIN_USERNAME already exists as a normal user; first admin not created");
            return;
        }
        Role admin = roleRepository.findById("ADMIN").orElseThrow();
        User user = new User();
        user.setUsername(username);
        user.setFirstName("Platform");
        user.setLastName("Admin");
        if (!email.isBlank()) {
            if (userRepository.existsByEmail(email)) {
                log.warn("ADMIN_EMAIL already belongs to another account; first admin not created");
                return;
            }
            user.setEmail(email);
        }
        user.setPassword(passwordEncoder.encode(password));
        user.setActive(true);
        Set<Role> roles = new HashSet<>();
        roles.add(admin);
        user.setRoles(roles);
        userRepository.save(user);
        log.info("First platform admin created");
    }
}
