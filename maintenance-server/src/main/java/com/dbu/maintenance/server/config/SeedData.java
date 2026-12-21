package com.dbu.maintenance.server.config;

import com.dbu.maintenance.domain.enums.TechnicianAvailability;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.server.persistence.UserEntity;
import com.dbu.maintenance.server.persistence.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
@Profile("dev")
public class SeedData {
    @Bean
    CommandLineRunner seed(UserRepository users, PasswordEncoder encoder) {
        return args -> {
            create(users, encoder, "admin", "Admin123!", "System Administrator", UserRole.ADMIN);
            create(users, encoder, "supervisor", "Supervisor123!", "Maintenance Supervisor", UserRole.SUPERVISOR);
            create(users, encoder, "technician", "Technician123!", "Sample Technician", UserRole.TECHNICIAN);
            UserEntity sample = users.findByUsername("technician").orElseThrow();
            if (sample.technicianSkills.isEmpty()) {
                sample.technicianSkills.add("General");
                sample.availability = TechnicianAvailability.AVAILABLE;
                users.save(sample);
            }
        };
    }

    private void create(UserRepository users, PasswordEncoder encoder, String username,
            String password, String fullName, UserRole role) {
        if (!users.existsByUsername(username)) {
            users.save(new UserEntity(username, encoder.encode(password), fullName, role));
        }
    }
}
