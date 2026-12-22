package com.caiotcruz.mygamelist.model;

import jakarta.persistence.*;
import lombok.Data;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Data
@Entity
@org.hibernate.annotations.DynamicUpdate
@Table(name = "tb_users")
public class User implements UserDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @JsonIgnore
    @Column(nullable = false)
    private String password;

    @JsonIgnore
    @lombok.ToString.Exclude
    @Column(name = "google_subject", unique = true)
    private String googleSubject;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String bio;

    @Column(columnDefinition = "TEXT")
    private String profilePicture;

    @Column(nullable = false)
    private int level = 1;

    @Column(nullable = false)
    private int experience = 0;

    @Column(nullable = false)
    private int tokenVersion = 0;

    @JsonIgnore
    @Column(name="legal_version",length=32)
    private String legalVersion;

    @JsonIgnore
    @Column(name="legal_accepted_at")
    private java.time.Instant legalAcceptedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=32)
    @org.hibernate.annotations.ColumnDefault("'PEOPLE_I_FOLLOW'")
    private com.caiotcruz.mygamelist.model.enums.MessagePolicy messagePolicy = com.caiotcruz.mygamelist.model.enums.MessagePolicy.PEOPLE_I_FOLLOW;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=16)
    @org.hibernate.annotations.ColumnDefault("'TEAL'")
    private com.caiotcruz.mygamelist.model.enums.ThemePreference theme = com.caiotcruz.mygamelist.model.enums.ThemePreference.TEAL;

    @Convert(converter = PlatformSetConverter.class)
    @Column(name = "displayed_platforms", nullable = false, length = 255)
    private java.util.Set<com.caiotcruz.mygamelist.model.enums.GamePlatform> displayedPlatforms =
            java.util.EnumSet.noneOf(com.caiotcruz.mygamelist.model.enums.GamePlatform.class);

    private boolean rotatingAvatar = false;

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Override
    public String getUsername() { return email; }

    @Override
    public String getPassword() { return password; }

    public boolean isRotatingAvatar() { return rotatingAvatar; }

    private boolean enabled = false;

    // Updated only by SanctionService, in the same transaction as the audit trail.
    @JsonIgnore @Column(nullable=false,insertable=false,updatable=false)
    @org.hibernate.annotations.ColumnDefault("false")
    private boolean banned;

    @JsonIgnore @Column(insertable=false,updatable=false)
    private java.time.Instant suspendedUntil;

    @JsonIgnore @Column(length=300,insertable=false,updatable=false)
    private String restrictionReason;

    @JsonIgnore
    public boolean isRestricted() {
        return banned || (suspendedUntil!=null && suspendedUntil.isAfter(java.time.Instant.now()));
    }

    @JsonIgnore
    private String verificationCode;
    @JsonIgnore
    private String resetTokenHash;
    @JsonIgnore
    private LocalDateTime resetTokenExpiry;

    @JsonIgnore
    private LocalDateTime verificationExpiry;

    @Override
    public boolean isAccountNonExpired() { return true; }
    @Override
    public boolean isAccountNonLocked() { return true; }
    @Override
    public boolean isCredentialsNonExpired() { return true; }

    @Override
    public boolean isEnabled() {
        return this.enabled;
    }
}
