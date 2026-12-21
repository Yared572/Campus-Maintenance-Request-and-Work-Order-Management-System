
package com.dbu.maintenance.server.controller;

import com.dbu.maintenance.domain.enums.RequestStatus;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.server.persistence.*;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPERVISOR')")
public class TechnicianPerformanceController {

    private final UserRepository userRepository;
    private final RequestRepository requestRepository;
    private final HistoryRepository historyRepository;

    public TechnicianPerformanceController(
            UserRepository userRepository,
            RequestRepository requestRepository,
            HistoryRepository historyRepository
    ) {
        this.userRepository = userRepository;
        this.requestRepository = requestRepository;
        this.historyRepository = historyRepository;
    }

    // ---------------------------------------------------------
    // ALL TECHNICIAN PERFORMANCE
    // ---------------------------------------------------------

    @GetMapping("/technician-performance")
    public List<Map<String, Object>> allPerformance() {

        List<UserEntity> technicians =
                userRepository.findAll()
                        .stream()
                        .filter(user -> user.role == UserRole.TECHNICIAN)
                        .toList();

        return technicians.stream()
                .map(this::performanceView)
                .toList();
    }

    // ---------------------------------------------------------
    // INDIVIDUAL TECHNICIAN PERFORMANCE
    // ---------------------------------------------------------

    @GetMapping("/technician-performance/{id}")
    public ResponseEntity<?> technicianPerformance(
            @PathVariable Long id
    ) {
        Optional<UserEntity> found = userRepository.findById(id);

        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        UserEntity technician = found.get();

        if (technician.role != UserRole.TECHNICIAN) {
            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "error",
                            "The selected account is not a technician."
                    ));
        }

        return ResponseEntity.ok(performanceView(technician));
    }

    // ---------------------------------------------------------
    // PERFORMANCE CALCULATION
    // ---------------------------------------------------------

    private Map<String, Object> performanceView(
            UserEntity technician
    ) {
        List<RequestEntity> requests =
                requestRepository.findAllByOrderByCreatedAtDesc()
                        .stream()
                        .filter(request ->
                                request.technician != null
                                && request.technician.id.equals(technician.id)
                        )
                        .toList();

        long total = requests.size();

        long completed = requests.stream()
                .filter(request ->
                        request.status == RequestStatus.COMPLETED)
                .count();

        long active = requests.stream()
                .filter(request -> isActive(request.status))
                .count();

        long overdue = requests.stream()
                .filter(request ->
                        request.dueAt != null
                        && request.dueAt.isBefore(Instant.now())
                        && !isFinal(request.status)
                )
                .count();

        List<Long> responseTimes = new ArrayList<>();
        List<Long> completionTimes = new ArrayList<>();

        for (RequestEntity request : requests) {

            List<HistoryEntity> history =
                    historyRepository
                            .findByRequestIdOrderByCreatedAtAsc(request.id);

            Optional<Instant> acceptedAt = history.stream()
                    .filter(entry ->
                            entry.status == RequestStatus.ACCEPTED)
                    .map(entry -> entry.createdAt)
                    .filter(Objects::nonNull)
                    .findFirst();

            if (acceptedAt.isPresent()
                    && request.createdAt != null) {

                long minutes = Duration.between(
                        request.createdAt,
                        acceptedAt.get()
                ).toMinutes();

                if (minutes >= 0) {
                    responseTimes.add(minutes);
                }
            }

            Optional<Instant> completedAt = history.stream()
                    .filter(entry ->
                            entry.status == RequestStatus.COMPLETED)
                    .map(entry -> entry.createdAt)
                    .filter(Objects::nonNull)
                    .findFirst();

            if (completedAt.isPresent()
                    && request.createdAt != null) {

                long minutes = Duration.between(
                        request.createdAt,
                        completedAt.get()
                ).toMinutes();

                if (minutes >= 0) {
                    completionTimes.add(minutes);
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("technicianId", technician.id);
        result.put("username", technician.username);
        result.put("fullName", technician.fullName);
        result.put("specialization", technician.specialization);
        result.put("active", technician.active);

        result.put("totalAssigned", total);
        result.put("completed", completed);
        result.put("activeWorkload", active);
        result.put("overdue", overdue);

        result.put("completionRate",
                total == 0
                        ? 0.0
                        : Math.round((completed * 10000.0) / total) / 100.0
        );

        result.put("averageResponseMinutes",
                average(responseTimes));

        result.put("averageCompletionMinutes",
                average(completionTimes));

        return result;
    }

    private double average(List<Long> values) {
        if (values.isEmpty()) {
            return 0.0;
        }

        return Math.round(
                values.stream()
                        .mapToLong(Long::longValue)
                        .average()
                        .orElse(0.0) * 100.0
        ) / 100.0;
    }

    private boolean isActive(RequestStatus status) {
        return status == RequestStatus.ASSIGNED
                || status == RequestStatus.ACCEPTED
                || status == RequestStatus.IN_PROGRESS
                || status == RequestStatus.ON_HOLD
                || status == RequestStatus.PENDING_VERIFICATION;
    }

    private boolean isFinal(RequestStatus status) {
        return status == RequestStatus.COMPLETED
                || status == RequestStatus.REJECTED;
    }
}
