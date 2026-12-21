package com.dbu.maintenance.server.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PasswordResetCodeRepository
        extends JpaRepository<PasswordResetCodeEntity, Long> {

    Optional<PasswordResetCodeEntity> findByEmailIgnoreCase(String email);
}