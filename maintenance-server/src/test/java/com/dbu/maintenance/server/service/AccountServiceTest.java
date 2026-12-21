package com.dbu.maintenance.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.argThat;

import com.dbu.maintenance.application.dto.Requests.RegisterUser;
import com.dbu.maintenance.application.dto.Requests.CreateTechnician;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.server.persistence.UserEntity;
import com.dbu.maintenance.server.persistence.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {
    @Mock
    private UserRepository users;
    @Mock
    private PasswordEncoder encoder;

    private AccountService service;

    @BeforeEach
    void setUp() {
        service = new AccountService(users, encoder);
    }

    @Test
    void registrationNormalizesFieldsAndCreatesStudent() {
        when(users.existsByUsername("DBU1234567")).thenReturn(false);
        when(users.existsByUniversityId("DBU1234567")).thenReturn(false);
        when(encoder.encode("password123")).thenReturn("encoded-password");
        when(users.save(any(UserEntity.class))).thenAnswer(invocation -> {
            UserEntity user = invocation.getArgument(0);
            user.id = 1L;
            return user;
        });

        var result = service.register(new RegisterUser(
                "password123", " Student One ", null, " dbu1234567 "));

        assertEquals("DBU1234567", result.get("username"));
        org.junit.jupiter.api.Assertions.assertFalse(result.containsKey("email"));
        assertEquals(UserRole.STUDENT, result.get("role"));
        verify(users).save(argThat(user -> "DBU1234567".equals(user.universityId)));
    }

    @Test
    void registrationRejectsMalformedUniversityId() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.register(new RegisterUser(
                        "password123", "Student One", null, "DBU123456")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(users, never()).save(any(UserEntity.class));
    }

    @Test
    void staffRegistrationWorks() {
        when(users.existsByUsername("DBU1234568")).thenReturn(false);
        when(users.existsByUniversityId("DBU1234568")).thenReturn(false);
        when(encoder.encode("password123")).thenReturn("encoded-password");
        when(users.save(any(UserEntity.class))).thenAnswer(invocation -> {
            UserEntity user = invocation.getArgument(0);
            user.id = 3L;
            return user;
        });

        var result = service.register(new RegisterUser(
                "password123", "Staff Worker", "STAFF", "DBU1234568"));

        assertEquals("DBU1234568", result.get("username"));
        assertEquals(UserRole.STAFF, result.get("role"));
        org.junit.jupiter.api.Assertions.assertFalse(result.containsKey("email"));
    }

    @Test
    void technicianRequiresAndStoresUniqueDbuIdAsUsername() {
        when(users.existsByUniversityId("DBU7654321")).thenReturn(false);
        when(users.existsByUsername("DBU7654321")).thenReturn(false);
        when(encoder.encode("password123")).thenReturn("encoded-password");
        when(users.save(any(UserEntity.class))).thenAnswer(invocation -> {
            UserEntity user = invocation.getArgument(0);
            user.id = 2L;
            return user;
        });

        var result = service.createTechnician(new CreateTechnician(
                "dbu7654321", "password123", "Technician", java.util.List.of("Electrical")));

        org.junit.jupiter.api.Assertions.assertFalse(result.containsKey("email"));
        verify(users).save(argThat(user -> "DBU7654321".equals(user.username)
                && "DBU7654321".equals(user.universityId)));
    }

    @Test
    void technicianRejectsInvalidDbuId() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createTechnician(new CreateTechnician(
                        "tech-user", "password123", "Technician", java.util.List.of("Electrical"))));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(users, never()).save(any(UserEntity.class));
    }

    @Test
    void publicRegistrationRejectsPrivilegedRoles() {
        when(users.existsByUsername("DBU1234567")).thenReturn(false);
        when(users.existsByUniversityId("DBU1234567")).thenReturn(false);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.register(new RegisterUser(
                        "password123", "Admin User", "ADMIN", "DBU1234567")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(users, never()).save(any(UserEntity.class));
    }
}
