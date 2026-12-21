
package com.dbu.maintenance.server.controller;

import com.dbu.maintenance.application.dto.Requests;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.domain.enums.RequestStatus;
import com.dbu.maintenance.server.persistence.*;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserManagementController {

    private final UserRepository userRepository;
    private final RequestRepository requestRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;

   public AdminUserManagementController(
        UserRepository userRepository,
        RequestRepository requestRepository,
        AuditLogRepository auditLogRepository,
        PasswordEncoder passwordEncoder
) {
    this.userRepository = userRepository;
    this.requestRepository = requestRepository;
    this.auditLogRepository = auditLogRepository;
    this.passwordEncoder = passwordEncoder;
}

    // ---------------------------------------------------------
    // LIST STUDENT AND STAFF ACCOUNTS
    // ---------------------------------------------------------

    @GetMapping
    public List<Map<String, Object>> users() {

        return userRepository.findByRoleInOrderByIdAsc(
                List.of(UserRole.STUDENT, UserRole.STAFF)
        ).stream()
                .map(this::userView)
                .toList();
    }

    // ---------------------------------------------------------
    // UPDATE STUDENT OR STAFF ACCOUNT
    // ---------------------------------------------------------

    @PutMapping("/{id}")
    public ResponseEntity<?> updateUser(
            @PathVariable("id") Long id,
            @RequestBody Requests.UserManagementUpdate input,
            Authentication authentication
    ) {

        Optional<UserEntity> found = userRepository.findById(id);

        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        UserEntity user = found.get();

        if (user.role != UserRole.STUDENT
                && user.role != UserRole.STAFF) {
            return forbidden(
                    "Only student and staff accounts can be managed here."
            );
        }

        if (input.fullName() == null
                || input.fullName().isBlank()) {
            return badRequest("Full name is required.");
        }

        if (input.email() == null
                || input.email().isBlank()) {
            return badRequest("Email address is required.");
        }

        String email = input.email().trim().toLowerCase();

        if (userRepository.existsByEmailAndIdNot(email, id)) {
            return conflict("This email address is already in use.");
        }

        UserRole newRole;

        try {
            newRole = UserRole.valueOf(
                    input.role().trim().toUpperCase()
            );
        } catch (Exception exception) {
            return badRequest("Role must be STUDENT or STAFF.");
        }

        if (newRole != UserRole.STUDENT
                && newRole != UserRole.STAFF) {
            return badRequest("Role must be STUDENT or STAFF.");
        }

        // Do not deactivate an account with unfinished requests.
        if (user.active && !input.active()) {

            boolean hasActiveRequests = requestRepository.findAll()
                    .stream()
                    .anyMatch(request ->
                            request.requester != null
                            && request.requester.id.equals(id)
                            && request.status != RequestStatus.COMPLETED
                            && request.status != RequestStatus.REJECTED
                    );

            if (hasActiveRequests) {
                return conflict(
                        "This account has unfinished maintenance requests. "
                        + "Complete or resolve them before deactivation."
                );
            }
        }

        String previousRole = user.role.name();
        boolean previousActive = user.active;

        user.fullName = input.fullName().trim();
        user.email = email;
        user.role = newRole;
        user.active = input.active();

        userRepository.save(user);

        UserEntity actor = userRepository
                .findByUsername(authentication.getName())
                .orElse(null);

        auditLogRepository.save(
                new AuditLogEntity(
                        actor,
                        "USER_UPDATED",
                        "USER",
                        user.id,
                        "Updated account " + user.username
                        + "; role: " + previousRole + " -> "
                        + newRole.name()
                        + "; active: " + previousActive + " -> "
                        + user.active
                )
        );

        return ResponseEntity.ok(userView(user));
    }
    // ---------------------------------------------------------
// ADMIN PASSWORD RESET
// ---------------------------------------------------------

@PostMapping("/{id}/password")
public ResponseEntity<?> resetPassword(
        @PathVariable("id") Long id,
        @RequestBody Requests.AdminPasswordReset input,
        Authentication authentication
) {
    Optional<UserEntity> found = userRepository.findById(id);

    if (found.isEmpty()) {
        return ResponseEntity.notFound().build();
    }

    UserEntity user = found.get();

    if (user.role != UserRole.STUDENT
            && user.role != UserRole.STAFF) {
        return forbidden(
                "Only student and staff passwords can be reset here."
        );
    }

    if (input.newPassword() == null
            || input.newPassword().length() < 8) {
        return badRequest(
                "New password must contain at least 8 characters."
        );
    }

    user.passwordHash = passwordEncoder.encode(input.newPassword());
    userRepository.save(user);

    UserEntity actor = userRepository
            .findByUsername(authentication.getName())
            .orElse(null);

    auditLogRepository.save(
            new AuditLogEntity(
                    actor,
                    "USER_PASSWORD_RESET",
                    "USER",
                    user.id,
                    "Password reset for account " + user.username
            )
    );

    return ResponseEntity.ok(
            Map.of("message", "Password reset successfully.")
    );
}

    // ---------------------------------------------------------
    // RESPONSE VIEW
    // ---------------------------------------------------------

    private Map<String, Object> userView(UserEntity user) {

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("id", user.id);
        result.put("username", user.username);
        result.put("fullName", user.fullName);
        result.put("email", user.email);
        result.put("role", user.role);
        result.put("active", user.active);

        return result;
    }

    // ---------------------------------------------------------
    // RESPONSE HELPERS
    // ---------------------------------------------------------

    private ResponseEntity<Map<String, String>> badRequest(
            String message
    ) {
        return ResponseEntity.badRequest()
                .body(Map.of("error", message));
    }

    private ResponseEntity<Map<String, String>> conflict(
            String message
    ) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", message));
    }

    private ResponseEntity<Map<String, String>> forbidden(
            String message
    ) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("error", message));
    }
}
