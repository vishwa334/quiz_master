package com.project.quizmasterbackend.models;

import lombok.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import jakarta.persistence.*;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@ToString(exclude = "password")
@Entity
@Table(name = "users") //annotations
public class User implements UserDetails {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private long userId;  // field21

    @Column(name = "first_name")
    private String firstName;

    @Column(name = "last_name")
    private String lastName;

    @Column(name = "username", unique = true)
    private String username;

    @Column(name = "password")
    private String password;

    @Column(name = "phone_number")
    private String phoneNumber;

    @Column(name = "is_active")
    private boolean isActive = true;

    /** Null only for accounts created before V2; every new account has one (unique, case-insensitive). */
    @Column(name = "email")
    private String email;

    /** When the person confirmed the address by its email link (or by using a link sent to it); null = not verified yet. */
    @Column(name = "email_verified_at")
    private java.time.Instant emailVerifiedAt;

    /** A new address the person asked for; it replaces email only once the link sent to it is used (null = no change pending). */
    @Column(name = "pending_email")
    private String pendingEmail;

    @Column(name = "pending_email_at")
    private java.time.Instant pendingEmailAt;

    /** True after an admin created the account with a temporary password; cleared by POST /api/me/password. */
    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword = false;

    @Column(name = "created_at", nullable = false)
    private java.time.Instant createdAt = java.time.Instant.now();

    /** The profile photo (a media_asset id), or null. */
    @Column(name = "photo_media_id")
    private Long photoMediaId;

    @org.hibernate.annotations.BatchSize(size = 100) // lists of users load their roles in batches, not one query per user
    @ManyToMany(fetch = FetchType.EAGER) // no cascade: roles are shared reference data
    @JoinTable(name = "user_role",
            joinColumns = {
                    @JoinColumn(name = "user_id")
            },
            inverseJoinColumns = {
                    @JoinColumn(name = "role_id")
            }
    )
    private Set<Role> roles;

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        Set<SimpleGrantedAuthority> authorities = new HashSet<>();
        this.roles.forEach(role -> authorities.add(new SimpleGrantedAuthority(role.getRoleName())));
        return authorities;
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return isActive;
    }
}
