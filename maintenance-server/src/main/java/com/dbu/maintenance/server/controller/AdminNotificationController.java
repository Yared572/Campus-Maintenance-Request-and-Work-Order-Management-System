
package com.dbu.maintenance.server.controller;

import com.dbu.maintenance.application.dto.Requests;
import com.dbu.maintenance.server.persistence.*;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/admin/notifications")
@PreAuthorize("hasRole('ADMIN')")
public class AdminNotificationController {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;

    public AdminNotificationController(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            AuditLogRepository auditLogRepository
    ) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.auditLogRepository = auditLogRepository;
    }

    // ---------------------------------------------------------
    // SEND ANNOUNCEMENT
    // ---------------------------------------------------------

    @PostMapping("/announcement")
    public ResponseEntity<?> sendAnnouncement(
            @RequestBody Requests.NotificationInput input,
            Authentication authentication
    ) {
        if (input.title() == null || input.title().isBlank()) {
            return badRequest("Announcement title is required.");
        }

        if (input.message() == null || input.message().isBlank()) {
            return badRequest("Announcement message is required.");
        }

        UserEntity sender = userRepository
                .findByUsername(authentication.getName())
                .orElse(null);

        if (sender == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "Admin account not found."));
        }

        List<UserEntity> recipients;

        if (input.recipientId() == null) {
            // Broadcast to every active account.
            recipients = userRepository.findAll()
                    .stream()
                    .filter(user -> user.active)
                    .toList();
        } else {
            Optional<UserEntity> recipient =
                    userRepository.findById(input.recipientId());

            if (recipient.isEmpty()) {
                return ResponseEntity.notFound().build();
            }

            if (!recipient.get().active) {
                return badRequest(
                        "Cannot send a notification to an inactive account."
                );
            }

            recipients = List.of(recipient.get());
        }

        String type = input.type() == null
                || input.type().isBlank()
                ? "ANNOUNCEMENT"
                : input.type().trim().toUpperCase();

        List<NotificationEntity> notifications = recipients
                .stream()
                .map(recipient -> new NotificationEntity(
                        recipient,
                        sender,
                        input.title().trim(),
                        input.message().trim(),
                        type
                ))
                .toList();

        notificationRepository.saveAll(notifications);

        auditLogRepository.save(
                new AuditLogEntity(
                        sender,
                        "ANNOUNCEMENT_SENT",
                        "NOTIFICATION",
                        null,
                        "Sent announcement to "
                                + recipients.size()
                                + " account(s): "
                                + input.title().trim()
                )
        );

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", "Announcement sent successfully.");
        response.put("recipientCount", recipients.size());
        response.put("title", input.title().trim());

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    private ResponseEntity<Map<String, String>> badRequest(
            String message
    ) {
        return ResponseEntity.badRequest()
                .body(Map.of("error", message));
    }
}
