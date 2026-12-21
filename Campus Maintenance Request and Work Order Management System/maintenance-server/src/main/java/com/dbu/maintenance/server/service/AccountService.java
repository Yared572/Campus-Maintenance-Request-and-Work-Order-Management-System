package com.dbu.maintenance.server.service;

import com.dbu.maintenance.application.dto.Requests.AdminPasswordReset;
import com.dbu.maintenance.application.dto.Requests.CreateTechnician;
import com.dbu.maintenance.application.dto.Requests.PasswordChange;
import com.dbu.maintenance.application.dto.Requests.PasswordResetConfirm;
import com.dbu.maintenance.application.dto.Requests.PasswordResetRequest;
import com.dbu.maintenance.application.dto.Requests.RegisterUser;
import com.dbu.maintenance.application.validation.AccountRules;
import com.dbu.maintenance.domain.enums.TechnicianAvailability;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.server.persistence.UserEntity;
import com.dbu.maintenance.server.persistence.UserRepository;
import jakarta.transaction.Transactional;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class AccountService {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AdminActionService adminActions;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<Long, ResetCode> resetCodes = new ConcurrentHashMap<>();

    private record ResetCode(String hash, Instant expiresAt, int attempts) {
    }

    @Autowired
    public AccountService(UserRepository users, PasswordEncoder encoder, AdminActionService adminActions) {
        this.users = users;
        this.encoder = encoder;
        this.adminActions = adminActions;
    }

    public AccountService(UserRepository users, PasswordEncoder encoder) {
        this(users, encoder, null);
    }

    public Map<String, Object> register(RegisterUser request) {
        if (request == null) {
            throw bad("Registration details are required");
        }
        String fullName = request.fullName() == null ? "" : request.fullName().trim();
        String universityId = request.universityId() == null ? ""
                : request.universityId().trim().toUpperCase(Locale.ROOT);
        if (request.password() == null || fullName.isBlank() || universityId.isBlank()) {
            throw bad("University ID, full name and password are required");
        }
        if (!AccountRules.validUniversityId(universityId)) {
            throw bad("University ID must start with DBU and be followed by exactly 7 digits");
        }
        String username = universityId;
        if (users.existsByUniversityId(universityId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That university ID is already registered");
        }
        requirePasswordLength(request.password());
        ensureUnique(username);

        UserRole role;
        try {
            role = UserRole.valueOf(request.role() == null ? "STUDENT" : request.role().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw bad("Choose Student or Staff");
        }
        if (role != UserRole.STUDENT && role != UserRole.STAFF) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Public registration is limited to student and staff accounts");
        }

        UserEntity user = new UserEntity(username, encoder.encode(request.password()), fullName, role);
        user.universityId = universityId;
        users.save(user);
        return userView(user);
    }

    public Map<String, Object> createTechnician(CreateTechnician request) {
        return createTechnician(request, null);
    }

    public Map<String, Object> createTechnician(CreateTechnician request, String actor) {
        if (request == null) {
            throw bad("Technician details are required");
        }
        String username = request.username() == null ? "" : request.username().trim();
        String fullName = request.fullName() == null ? "" : request.fullName().trim();
        if (username.isBlank() || fullName.isBlank() || request.password() == null) {
            throw bad("Technician ID, full name and password are required");
        }
        username = username.toUpperCase(Locale.ROOT);
        if (!AccountRules.validUniversityId(username)) {
            throw bad("Technician ID must start with DBU and be followed by exactly 7 digits");
        }
        if (users.existsByUniversityId(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That university ID is already registered");
        }
        requirePasswordLength(request.password());
        ensureUnique(username);

        Set<String> skills = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (request.skills() != null) {
            request.skills().stream()
                    .filter(skill -> skill != null && !skill.isBlank())
                    .map(String::trim)
                    .forEach(skills::add);
        }
        if (skills.isEmpty()) {
            throw bad("Add at least one technician skill or trade");
        }

        UserEntity technician = new UserEntity(username, encoder.encode(request.password()), fullName, UserRole.TECHNICIAN);
        technician.universityId = username;
        technician.technicianSkills.addAll(skills);
        technician.availability = TechnicianAvailability.AVAILABLE;
        users.save(technician);
        if (adminActions != null && actor != null) {
            adminActions.recordUser(actor, "Created technician " + technician.username, null, technician);
        }
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("id", technician.id);
        result.put("username", technician.username);
        result.put("fullName", technician.fullName);
        result.put("role", technician.role);
        result.put("skills", List.copyOf(technician.technicianSkills));
        result.put("availability", technician.availability);
        result.put("activeWorkload", 0);
        result.put("availableForAssignment", true);
        return result;
    }

    public Map<String, String> resetTechnicianPassword(long id, AdminPasswordReset request) {
        return resetTechnicianPassword(id, request, null);
    }

    public Map<String, String> resetTechnicianPassword(long id, AdminPasswordReset request, String actor) {
        UserEntity technician = users.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
        require(technician.role == UserRole.TECHNICIAN, "The selected account is not a technician");
        if (request == null || request.newPassword() == null) {
            throw bad("New password must contain at least 8 characters");
        }
        requirePasswordLength(request.newPassword());
        String before = adminActions == null || actor == null ? null : adminActions.userState(technician);
        technician.passwordHash = encoder.encode(request.newPassword());
        if (before != null) {
            adminActions.recordUser(actor, "Reset password for " + technician.username, before, technician);
        }
        return Map.of("message", "Technician password reset successfully");
    }

    public void changePassword(String username, PasswordChange request) {
        UserEntity user = findActiveUser(username);
        if (request.currentPassword() == null || !encoder.matches(request.currentPassword(), user.passwordHash)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Current password is incorrect");
        }
        requirePasswordLength(request.newPassword());
        if (encoder.matches(request.newPassword(), user.passwordHash)) {
            throw bad("Choose a password you have not used before");
        }
        String before = adminActions == null || user.role != UserRole.ADMIN ? null : adminActions.userState(user);
        user.passwordHash = encoder.encode(request.newPassword());
        if (before != null) {
            adminActions.recordUser(username, "Changed administrator password", before, user);
        }
    }

    public void requestPasswordReset(PasswordResetRequest request) {
        if (request == null || request.username() == null || request.username().isBlank()) {
            return;
        }
        users.findByUsername(request.username().trim())
                .filter(user -> user.active)
                .ifPresent(user -> {
                    String code = String.format(Locale.ROOT, "%06d", secureRandom.nextInt(1_000_000));
                    resetCodes.put(user.id, new ResetCode(encoder.encode(code), Instant.now().plusSeconds(900), 0));
                    System.out.println("\n[LOCAL DEVELOPMENT ONLY] Password reset code for " + user.username + ": " + code
                            + " (expires in 15 minutes)\n");
                });
    }

    public void confirmPasswordReset(PasswordResetConfirm request) {
        if (request == null || request.username() == null) {
            throw bad("Enter your username and reset code");
        }
        UserEntity user = users.findByUsername(request.username().trim()).filter(account -> account.active).orElse(null);
        ResetCode reset = user == null ? null : resetCodes.get(user.id);
        if (reset == null || Instant.now().isAfter(reset.expiresAt())) {
            throw bad("Reset code is invalid or expired. Request a new code.");
        }
        if (reset.attempts() >= 5) {
            resetCodes.remove(user.id);
            throw bad("Too many incorrect codes. Request a new reset code.");
        }
        if (request.code() == null || !encoder.matches(request.code().trim(), reset.hash())) {
            resetCodes.put(user.id, new ResetCode(reset.hash(), reset.expiresAt(), reset.attempts() + 1));
            throw bad("Reset code is incorrect. Check the server console and try again.");
        }
        requirePasswordLength(request.newPassword());
        if (encoder.matches(request.newPassword(), user.passwordHash)) {
            throw bad("Choose a password you have not used before");
        }
        user.passwordHash = encoder.encode(request.newPassword());
        resetCodes.remove(user.id);
    }

    public UserEntity user(String username) {
        return users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private UserEntity findActiveUser(String username) {
        UserEntity user = user(username);
        if (!user.active) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account is inactive");
        }
        return user;
    }

    private void ensureUnique(String username) {
        if (users.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Username '" + username + "' already exists. Choose a different username.");
        }
    }

    private void requirePasswordLength(String password) {
        if (!AccountRules.validPassword(password)) {
            throw bad("Password must contain at least 8 characters");
        }
    }

    private Map<String, Object> userView(UserEntity user) {
        Map<String, Object> view = new java.util.LinkedHashMap<>();
        view.put("id", user.id);
        view.put("username", user.username);
        view.put("fullName", user.fullName);
        view.put("role", user.role);
        return view;
    }

    private void require(boolean valid, String message) {
        if (!valid) {
            throw bad(message);
        }
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
