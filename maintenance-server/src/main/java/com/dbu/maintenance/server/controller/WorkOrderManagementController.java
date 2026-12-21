
package com.dbu.maintenance.server.controller;

import com.dbu.maintenance.application.dto.Requests;
import com.dbu.maintenance.domain.enums.RequestStatus;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.server.persistence.*;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/work-orders")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPERVISOR')")
public class WorkOrderManagementController {

    private final RequestRepository requestRepository;
    private final UserRepository userRepository;
    private final HistoryRepository historyRepository;
    private final AuditLogRepository auditLogRepository;
    private final NotificationRepository notificationRepository;

    public WorkOrderManagementController(
            RequestRepository requestRepository,
            UserRepository userRepository,
            HistoryRepository historyRepository,
            AuditLogRepository auditLogRepository,
            NotificationRepository notificationRepository
    ) {
        this.requestRepository = requestRepository;
        this.userRepository = userRepository;
        this.historyRepository = historyRepository;
        this.auditLogRepository = auditLogRepository;
        this.notificationRepository = notificationRepository;
    }

    // ---------------------------------------------------------
    // LIST ALL WORK ORDERS
    // ---------------------------------------------------------

    @GetMapping
    public List<Map<String, Object>> allWorkOrders() {

        return requestRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(this::workOrderView)
                .toList();
    }

    // ---------------------------------------------------------
    // LIST OVERDUE WORK ORDERS
    // ---------------------------------------------------------

    @GetMapping("/overdue")
    public List<Map<String, Object>> overdueWorkOrders() {

        Instant now = Instant.now();

        return requestRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .filter(request ->
                        request.dueAt != null
                        && request.dueAt.isBefore(now)
                        && !isFinal(request.status)
                )
                .map(this::workOrderView)
                .toList();
    }

    // ---------------------------------------------------------
    // REASSIGN WORK ORDER
    // ---------------------------------------------------------


@PutMapping("/{id}/reassign")
public ResponseEntity<?> reassign(
        @PathVariable("id") Long id,
        @RequestBody Requests.ReassignAssignment input,
        Authentication authentication
) {

    Optional<RequestEntity> found =
            requestRepository.findById(id);

    if (found.isEmpty()) {
        return ResponseEntity.notFound().build();
    }

    if (input.technicianId() == null) {
        return badRequest("Select a technician.");
    }

    RequestEntity request = found.get();

    if (request.status != RequestStatus.ASSIGNED
            && request.status != RequestStatus.ACCEPTED
            && request.status != RequestStatus.IN_PROGRESS
            && request.status != RequestStatus.ON_HOLD
            && request.status != RequestStatus.REOPENED) {
        return conflict(
                "This work order cannot be reassigned in its current status."
        );
    }

    Optional<UserEntity> technicianFound =
            userRepository.findById(input.technicianId());

    if (technicianFound.isEmpty()) {
        return badRequest("Technician was not found.");
    }

    UserEntity newTechnician = technicianFound.get();

    if (newTechnician.role != UserRole.TECHNICIAN
            || !newTechnician.active) {
        return badRequest(
                "The selected account is not an active technician."
        );
    }

    UserEntity actor = currentUser(authentication);

    if (actor == null) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    UserEntity previousTechnician = request.technician;

    boolean sameTechnician = previousTechnician != null
            && previousTechnician.id.equals(newTechnician.id);

    if (input.reason() == null || input.reason().isBlank()) {
        return badRequest("A reassignment reason is required.");
    }

    // Change technician only when necessary.
    if (!sameTechnician) {
        request.technician = newTechnician;
        request.status = RequestStatus.ASSIGNED;
    }

    // Save new instructions.
    if (input.instructions() != null
            && !input.instructions().isBlank()) {
        request.instructions = input.instructions().trim();
    }

    request.updatedAt = Instant.now();
    requestRepository.save(request);

    String details;

    if (sameTechnician) {
        details = "Work order instructions updated for "
                + newTechnician.username + ".";
    } else {
        String previousName = previousTechnician == null
                ? "Unassigned"
                : previousTechnician.username;

        details = "Reassigned from "
                + previousName
                + " to "
                + newTechnician.username
                + ". Reason: "
                + input.reason().trim();
    }

    historyRepository.save(
            new HistoryEntity(
                    request,
                    actor,
                    request.status,
                    details
            )
    );

    auditLogRepository.save(
            new AuditLogEntity(
                    actor,
                    sameTechnician
                            ? "WORK_ORDER_INSTRUCTIONS_UPDATED"
                            : "WORK_ORDER_REASSIGNED",
                    "WORK_ORDER",
                    request.id,
                    details
            )
    );

    // Notify only when a different technician is assigned.
    if (!sameTechnician) {
        notificationRepository.save(
                new NotificationEntity(
                        newTechnician,
                        actor,
                        "New work order assignment",
                        "Work order " + request.requestNumber
                                + " has been assigned to you.",
                        "ASSIGNMENT"
                )
        );
    }

    return ResponseEntity.ok(workOrderView(request));
}


    // ---------------------------------------------------------
    // SET OR UPDATE DUE DATE
    // ---------------------------------------------------------

    @PutMapping("/{id}/due-date")
    public ResponseEntity<?> updateDueDate(
            @PathVariable("id") Long id,
            @RequestBody Requests.DueDateUpdate input,
            Authentication authentication
    ) {

        Optional<RequestEntity> found =
                requestRepository.findById(id);

        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        if (input.dueAt() == null) {
            return badRequest("A due date is required.");
        }

        RequestEntity request = found.get();

        if (isFinal(request.status)) {
            return conflict(
                    "A completed or rejected work order cannot have its due date changed."
            );
        }

        if (input.dueAt().isBefore(request.createdAt)) {
            return badRequest(
                    "The due date cannot be earlier than the request creation date."
            );
        }

        UserEntity actor = currentUser(authentication);

        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        request.dueAt = input.dueAt();
        request.updatedAt = Instant.now();

        requestRepository.save(request);

        String details = "Due date updated to " + input.dueAt();

        historyRepository.save(
                new HistoryEntity(
                        request,
                        actor,
                        request.status,
                        details
                )
        );

        auditLogRepository.save(
                new AuditLogEntity(
                        actor,
                        "WORK_ORDER_DUE_DATE_UPDATED",
                        "WORK_ORDER",
                        request.id,
                        details
                )
        );

        return ResponseEntity.ok(workOrderView(request));
    }

    // ---------------------------------------------------------
    // EMERGENCY PRIORITIZATION
    // ---------------------------------------------------------

    @PutMapping("/{id}/emergency")
    public ResponseEntity<?> updateEmergency(
            @PathVariable("id") Long id,
            @RequestBody Requests.EmergencyPriorityUpdate input,
            Authentication authentication
    ) {

        Optional<RequestEntity> found =
                requestRepository.findById(id);

        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        RequestEntity request = found.get();

        if (isFinal(request.status)) {
            return conflict(
                    "Emergency priority cannot be changed on a completed or rejected request."
            );
        }

        if (input.emergency()
                && (input.reason() == null || input.reason().isBlank())) {
            return badRequest(
                    "Provide a reason for emergency prioritization."
            );
        }

        UserEntity actor = currentUser(authentication);

        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        request.emergency = input.emergency();

        request.emergencyReason = input.emergency()
                ? input.reason().trim()
                : null;

        if (input.emergency()) {
            request.priority =
                    com.dbu.maintenance.domain.enums.PriorityLevel.URGENT;
        }

        request.updatedAt = Instant.now();

        requestRepository.save(request);

        String details = input.emergency()
                ? "Marked as emergency. Reason: " + input.reason().trim()
                : "Emergency priority removed.";

        historyRepository.save(
                new HistoryEntity(
                        request,
                        actor,
                        request.status,
                        details
                )
        );

        auditLogRepository.save(
                new AuditLogEntity(
                        actor,
                        input.emergency()
                                ? "EMERGENCY_PRIORITY_ENABLED"
                                : "EMERGENCY_PRIORITY_REMOVED",
                        "WORK_ORDER",
                        request.id,
                        details
                )
        );

        if (request.technician != null) {
            notificationRepository.save(
                    new NotificationEntity(
                            request.technician,
                            actor,
                            "Work order priority updated",
                            "Work order " + request.requestNumber
                                    + ": " + details,
                            "PRIORITY"
                    )
            );
        }

        return ResponseEntity.ok(workOrderView(request));
    }

    // ---------------------------------------------------------
    // RESPONSE VIEW
    // ---------------------------------------------------------

    private Map<String, Object> workOrderView(RequestEntity request) {

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("id", request.id);
        result.put("requestNumber", request.requestNumber);
        result.put("title", request.title);
        result.put("description", request.description);
        result.put("category", request.category);
        result.put("building", request.building);
        result.put("room", request.room);
        result.put("priority", request.priority);
        result.put("status", request.status);

        result.put(
                "requester",
                request.requester == null
                        ? null
                        : request.requester.username
        );

        result.put(
                "technician",
                request.technician == null
                        ? null
                        : request.technician.username
        );

        result.put("instructions", request.instructions);
        result.put("emergency", request.emergency);
        result.put("emergencyReason", request.emergencyReason);
        result.put("dueAt", request.dueAt);
        result.put("createdAt", request.createdAt);
        result.put("updatedAt", request.updatedAt);

        return result;
    }

    // ---------------------------------------------------------
    // HELPERS
    // ---------------------------------------------------------

    private UserEntity currentUser(Authentication authentication) {
        return userRepository
                .findByUsername(authentication.getName())
                .orElse(null);
    }

    private boolean isFinal(RequestStatus status) {
        return status == RequestStatus.COMPLETED
                || status == RequestStatus.REJECTED;
    }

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
}
