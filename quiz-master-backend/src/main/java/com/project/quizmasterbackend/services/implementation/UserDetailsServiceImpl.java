package com.project.quizmasterbackend.services.implementation;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.UserRepository;

@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepository;

    public UserDetailsServiceImpl(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Finds the account by username, else by email (case-insensitive). */
    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String usernameOrEmail) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(usernameOrEmail);
        if (user == null && usernameOrEmail != null && usernameOrEmail.contains("@")) {
            user = userRepository.findByEmail(usernameOrEmail.trim());
        }
        if (user != null)
            return user;
        throw new UsernameNotFoundException("User Not Found!");
    }
}
