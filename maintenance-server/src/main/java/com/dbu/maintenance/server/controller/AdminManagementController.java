
package com.dbu.maintenance.server.controller;

import com.dbu.maintenance.application.dto.Requests;
import com.dbu.maintenance.server.persistence.*;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminManagementController {

    private final BuildingRepository buildingRepository;
    private final CategoryRepository categoryRepository;
    private final AuditLogRepository auditLogRepository;
    private final SystemSettingRepository systemSettingRepository;
    private final UserRepository userRepository;

    public AdminManagementController(
            BuildingRepository buildingRepository,
            CategoryRepository categoryRepository,
            AuditLogRepository auditLogRepository,
            SystemSettingRepository systemSettingRepository,
            UserRepository userRepository
    ) {
        this.buildingRepository = buildingRepository;
        this.categoryRepository = categoryRepository;
        this.auditLogRepository = auditLogRepository;
        this.systemSettingRepository = systemSettingRepository;
        this.userRepository = userRepository;
    }

    // ---------------------------------------------------------
    // BUILDING MANAGEMENT
    // ---------------------------------------------------------

    @GetMapping("/buildings")
    public List<Map<String, Object>> buildings() {
        return buildingRepository.findAll()
                .stream()
                .sorted(Comparator.comparing(b -> b.name.toLowerCase()))
                .map(this::buildingView)
                .toList();
    }

    @PostMapping("/buildings")
    public ResponseEntity<?> createBuilding(
            @RequestBody Requests.BuildingInput input,
            Authentication authentication
    ) {
        if (input.name() == null || input.name().isBlank()) {
            return badRequest("Building name is required.");
        }

        String name = input.name().trim();

        if (buildingRepository.existsByNameIgnoreCase(name)) {
            return conflict("A building with this name already exists.");
        }
        if (input.buildingNumber() == null
        || input.buildingNumber().isBlank()) {
    return badRequest("Building number is required.");
}

String buildingNumber = input.buildingNumber().trim();

if (buildingRepository.existsByBuildingNumberIgnoreCase(buildingNumber)) {
    return conflict("A building with this number already exists.");
}

       BuildingEntity building = new BuildingEntity(
        buildingNumber,
        name,
        clean(input.location()),
        clean(input.description()),
        input.active()
);

        buildingRepository.save(building);

        recordAudit(
                authentication,
                "BUILDING_CREATED",
                "BUILDING",
                building.id,
                "Created building: " + building.name
        );

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(buildingView(building));
    }


    @PutMapping("/buildings/{id}")
    public ResponseEntity<?> updateBuilding(
           @PathVariable("id") Long id,
            @RequestBody Requests.BuildingInput input,
            Authentication authentication
    ) {
        Optional<BuildingEntity> found =
                buildingRepository.findById(id);

        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        if (input.name() == null || input.name().isBlank()) {
            return badRequest("Building name is required.");
        }
        if (input.buildingNumber() == null
        || input.buildingNumber().isBlank()) {
    return badRequest("Building number is required.");
}

String buildingNumber = input.buildingNumber().trim();

if (buildingRepository
        .existsByBuildingNumberIgnoreCaseAndIdNot(
                buildingNumber, id)) {
    return conflict("Another building already uses this number.");
}

        BuildingEntity building = found.get();
        String name = input.name().trim();

        boolean duplicate = buildingRepository
                .findAll()
                .stream()
                .anyMatch(other ->
                        !other.id.equals(id)
                        && other.name.equalsIgnoreCase(name)
                );

        if (duplicate) {
            return conflict("Another building already uses this name.");
        }

        building.name = name;
        building.buildingNumber = buildingNumber;
        building.location = clean(input.location());
        building.description = clean(input.description());
        building.active = input.active();
        building.updatedAt = Instant.now();

        buildingRepository.save(building);

        recordAudit(
                authentication,
                "BUILDING_UPDATED",
                "BUILDING",
                building.id,
                "Updated building: " + building.name
        );

        return ResponseEntity.ok(buildingView(building));
    }

    // ---------------------------------------------------------
    // MAINTENANCE CATEGORY MANAGEMENT
    // ---------------------------------------------------------

    @GetMapping("/categories")
    public List<Map<String, Object>> categories() {
        return categoryRepository.findAll()
                .stream()
                .sorted(Comparator.comparing(c -> c.name.toLowerCase()))
                .map(this::categoryView)
                .toList();
    }

    @PostMapping("/categories")
    public ResponseEntity<?> createCategory(
            @RequestBody Requests.CategoryInput input,
            Authentication authentication
    ) {
        if (input.name() == null || input.name().isBlank()) {
            return badRequest("Category name is required.");
        }

        String name = input.name().trim();

        if (categoryRepository.existsByNameIgnoreCase(name)) {
            return conflict("This maintenance category already exists.");
        }

        CategoryEntity category = new CategoryEntity(
                name,
                clean(input.description()),
                input.defaultPriority(),
                input.active()
        );

        categoryRepository.save(category);

        recordAudit(
                authentication,
                "CATEGORY_CREATED",
                "CATEGORY",
                category.id,
                "Created category: " + category.name
        );

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(categoryView(category));
    }

    @PutMapping("/categories/{id}")
    public ResponseEntity<?> updateCategory(
           @PathVariable("id") Long id,
            @RequestBody Requests.CategoryInput input,
            Authentication authentication
    ) {
        Optional<CategoryEntity> found =
                categoryRepository.findById(id);

        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        if (input.name() == null || input.name().isBlank()) {
            return badRequest("Category name is required.");
        }

        CategoryEntity category = found.get();
        String name = input.name().trim();

        boolean duplicate = categoryRepository
                .findAll()
                .stream()
                .anyMatch(other ->
                        !other.id.equals(id)
                        && other.name.equalsIgnoreCase(name)
                );

        if (duplicate) {
            return conflict("Another category already uses this name.");
        }

        category.name = name;
        category.description = clean(input.description());
        category.defaultPriority = input.defaultPriority() == null
                ? com.dbu.maintenance.domain.enums.PriorityLevel.NORMAL
                : input.defaultPriority();
        category.active = input.active();
        category.updatedAt = Instant.now();

        categoryRepository.save(category);

        recordAudit(
                authentication,
                "CATEGORY_UPDATED",
                "CATEGORY",
                category.id,
                "Updated category: " + category.name
        );

        return ResponseEntity.ok(categoryView(category));
    }

    // ---------------------------------------------------------
    // AUDIT LOGS
    // ---------------------------------------------------------

    @GetMapping("/audit-logs")
    public List<Map<String, Object>> auditLogs() {
        return auditLogRepository.findTop500ByOrderByCreatedAtDesc()
                .stream()
                .map(this::auditView)
                .toList();
    }

    // ---------------------------------------------------------
    // SYSTEM SETTINGS
    // ---------------------------------------------------------

    @GetMapping("/settings")
    public List<Map<String, Object>> settings() {
        return systemSettingRepository.findAll()
                .stream()
                .sorted(Comparator.comparing(s -> s.settingKey))
                .map(this::settingView)
                .toList();
    }

    @PutMapping("/settings/{key}")
    public ResponseEntity<?> updateSetting(
            @PathVariable String key,
            @RequestBody Requests.SystemSettingInput input,
            Authentication authentication
    ) {
        if (key == null || key.isBlank()) {
            return badRequest("Setting key is required.");
        }

        if (input.value() == null) {
            return badRequest("Setting value is required.");
        }

        String normalizedKey = key.trim().toUpperCase();

        Optional<SystemSettingEntity> found =
                systemSettingRepository.findBySettingKey(normalizedKey);

        UserEntity actor = userRepository
                .findByUsername(authentication.getName())
                .orElse(null);

        SystemSettingEntity setting;

        if (found.isPresent()) {
            setting = found.get();
            setting.settingValue = input.value();
            setting.description = clean(input.description());
            setting.updatedBy = actor;
            setting.updatedAt = Instant.now();
        } else {
            setting = new SystemSettingEntity(
                    normalizedKey,
                    input.value(),
                    clean(input.description()),
                    actor
            );
        }

        systemSettingRepository.save(setting);

        recordAudit(
                authentication,
                "SYSTEM_SETTING_UPDATED",
                "SYSTEM_SETTING",
                setting.id,
                "Updated setting: " + normalizedKey
        );

        return ResponseEntity.ok(settingView(setting));
    }

    // ---------------------------------------------------------
    // PRIVATE HELPERS
    // ---------------------------------------------------------

    private void recordAudit(
            Authentication authentication,
            String action,
            String entityType,
            Long entityId,
            String details
    ) {
        UserEntity actor = userRepository
                .findByUsername(authentication.getName())
                .orElse(null);

        auditLogRepository.save(
                new AuditLogEntity(
                        actor,
                        action,
                        entityType,
                        entityId,
                        details
                )
        );
    }

    private Map<String, Object> buildingView(BuildingEntity b) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", b.id);
        result.put("buildingNumber", b.buildingNumber);
        result.put("name", b.name);
        result.put("location", b.location);
        result.put("description", b.description);
        result.put("active", b.active);
        result.put("createdAt", b.createdAt);
        result.put("updatedAt", b.updatedAt);
        return result;
    }

    private Map<String, Object> categoryView(CategoryEntity c) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", c.id);
        result.put("name", c.name);
        result.put("description", c.description);
        result.put("defaultPriority", c.defaultPriority);
        result.put("active", c.active);
        result.put("createdAt", c.createdAt);
        result.put("updatedAt", c.updatedAt);
        return result;
    }

    private Map<String, Object> auditView(AuditLogEntity a) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", a.id);
        result.put("actor", a.actor == null ? null : a.actor.username);
        result.put("action", a.action);
        result.put("entityType", a.entityType);
        result.put("entityId", a.entityId);
        result.put("details", a.details);
        result.put("createdAt", a.createdAt);
        return result;
    }

    private Map<String, Object> settingView(SystemSettingEntity s) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", s.id);
        result.put("key", s.settingKey);
        result.put("value", s.settingValue);
        result.put("description", s.description);
        result.put("updatedBy",
                s.updatedBy == null ? null : s.updatedBy.username);
        result.put("updatedAt", s.updatedAt);
        return result;
    }

    private String clean(String value) {
        return value == null || value.isBlank()
                ? null
                : value.trim();
    }

    private ResponseEntity<Map<String, String>> badRequest(String message) {
        return ResponseEntity.badRequest()
                .body(Map.of("error", message));
    }

    private ResponseEntity<Map<String, String>> conflict(String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", message));
    }
}
