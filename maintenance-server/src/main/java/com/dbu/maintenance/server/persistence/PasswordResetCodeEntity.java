package com.dbu.maintenance.server.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
    name = "password_reset_codes",
    indexes = {
        @Index(name = "idx_password_reset_email", columnList = "email")
    }
)
public class PasswordResetCodeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 255)
    public String email;

    @Column(nullable = false, length = 100)
    public String codeHash;

    @Column(length = 100)
    public String resetTokenHash;

    @Column(nullable = false)
    public Instant createdAt;

    @Column(nullable = false)
    public Instant expiresAt;

    @Column(nullable = false)
    public int failedAttempts = 0;

    @Column(nullable = false)
    public boolean verified = false;

    @Column(nullable = false)
    public boolean used = false;

    public PasswordResetCodeEntity() {}
}
