
package com.dbu.maintenance.server.controller;

import com.dbu.maintenance.server.persistence.*;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;
import com.dbu.maintenance.application.dto.Requests;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationRepository notificationRepository;
private final UserRepository userRepository;
private final AuditLogRepository auditLogRepository;

   public NotificationController(
        NotificationRepository notificationRepository,
        UserRepository userRepository,
        AuditLogRepository auditLogRepository
) {
    this.notificationRepository = notificationRepository;
    this.userRepository = userRepository;
    this.auditLogRepository = auditLogRepository;
}

    // ---------------------------------------------------------
    // GET CURRENT USER'S NOTIFICATIONS
    // ---------------------------------------------------------

    @GetMapping
    public ResponseEntity<?> myNotifications(
            Authentication authentication
    ) {
        UserEntity user = currentUser(authentication);

        if (user == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "User account not found."));
        }

        List<Map<String, Object>> result =
                notificationRepository
                        .findByRecipientUsernameOrderByCreatedAtDesc(
                                user.username
                        )
                        .stream()
                        .map(this::notificationView)
                        .toList();

        return ResponseEntity.ok(result);
    }

    // ---------------------------------------------------------
    // GET UNREAD NOTIFICATIONS
    // ---------------------------------------------------------

    @GetMapping("/unread")
    public ResponseEntity<?> unreadNotifications(
            Authentication authentication
    ) {
        UserEntity user = currentUser(authentication);

        if (user == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "User account not found."));
        }

        List<Map<String, Object>> result =
                notificationRepository
                        .findByRecipientUsernameAndReadFalseOrderByCreatedAtDesc(
                                user.username
                        )
                        .stream()
                        .map(this::notificationView)
                        .toList();

        return ResponseEntity.ok(result);
    }

    // ---------------------------------------------------------
    // MARK A NOTIFICATION AS READ
    // ---------------------------------------------------------

    @PutMapping("/{id}/read")
    public ResponseEntity<?> markAsRead(
            @PathVariable Long id,
            Authentication authentication
    ) {
        UserEntity user = currentUser(authentication);

        if (user == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("error", "User account not found."));
        }

        Optional<NotificationEntity> found =
                notificationRepository.findById(id);

        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        NotificationEntity notification = found.get();

        // A user can only change their own notification.
        if (!notification.recipient.id.equals(user.id)) {
            return ResponseEntity.status(403)
                    .body(Map.of(
                            "error",
                            "You cannot update another user's notification."
                    ));
        }

        notification.read = true;
        notificationRepository.save(notification);

        return ResponseEntity.ok(notificationView(notification));
    }
        // ---------------------------------------------------------
    // ADMIN SENDS NOTIFICATIONS AND ANNOUNCEMENTS
    // ---------------------------------------------------------


    @PostMapping("/admin/send")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> sendNotification(
            @RequestBody Requests.NotificationInput input,
            Authentication authentication
    ) {

        if (input.title() == null || input.title().isBlank()) {
            return ResponseEntity.badRequest().body(
                    Map.of("error", "Notification title is required.")
            );
        }

        if (input.message() == null || input.message().isBlank()) {
            return ResponseEntity.badRequest().body(
                    Map.of("error", "Notification message is required.")
            );
        }

        String username = input.recipientUsername() == null
                ? ""
                : input.recipientUsername().trim();

        if (input.recipientId() != null && !username.isEmpty()) {
            return ResponseEntity.badRequest().body(
                    Map.of("error", "Enter either a recipient ID or username, not both.")
            );
        }

        UserEntity sender = currentUser(authentication);

        if (sender == null) {
            return ResponseEntity.status(401).body(
                    Map.of("error", "Admin account not found.")
            );
        }

        List<UserEntity> recipients;

        if (input.recipientId() != null) {
            Optional<UserEntity> recipient =
                    userRepository.findById(input.recipientId());

            if (recipient.isEmpty() || !recipient.get().active) {
                return ResponseEntity.badRequest().body(
                        Map.of("error", "Active recipient not found.")
                );
            }

            recipients = List.of(recipient.get());

        } else if (!username.isEmpty()) {
            Optional<UserEntity> recipient =
                    userRepository.findByUsername(username);

            if (recipient.isEmpty() || !recipient.get().active) {
                return ResponseEntity.badRequest().body(
                        Map.of("error", "Active recipient username not found.")
                );
            }

            recipients = List.of(recipient.get());

        } else {
            recipients = userRepository.findAll()
                    .stream()
                    .filter(user -> user.active)
                    .toList();
        }

        if (recipients.isEmpty()) {
            return ResponseEntity.badRequest().body(
                    Map.of("error", "No active recipients found.")
            );
        }

        String type = input.type() == null || input.type().isBlank()
                ? "ANNOUNCEMENT"
                : input.type().trim().toUpperCase();

        List<NotificationEntity> notifications = recipients.stream()
                .map(recipient -> new NotificationEntity(
                        recipient,
                        sender,
                        input.title().trim(),
                        input.message().trim(),
                        type
                ))
                .toList();

        List<NotificationEntity> saved =
                notificationRepository.saveAll(notifications);

        auditLogRepository.save(
                new AuditLogEntity(
                        sender,
                        input.recipientId() == null && username.isEmpty()
                                ? "ANNOUNCEMENT_SENT"
                                : "NOTIFICATION_SENT",
                        "NOTIFICATION",
                        null,
                        "Sent notification to "
                                + saved.size() + " recipient(s)."
                )
        );

        return ResponseEntity.status(201).body(
                Map.of(
                        "message", "Notification sent successfully.",
                        "recipientCount", saved.size()
                )
        );
    }


    // ---------------------------------------------------------
    // ADMIN VIEW ALL SENT NOTIFICATIONS
    // ---------------------------------------------------------

    @GetMapping("/admin/all")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> allNotifications() {

        List<Map<String, Object>> result =
                notificationRepository
                        .findAllByOrderByCreatedAtDesc()
                        .stream()
                        .map(notification -> {
                            Map<String, Object> item =
                                    notificationView(notification);

                            item.put(
                                    "recipientId",
                                    notification.recipient.id
                            );

                            item.put(
                                    "recipient",
                                    notification.recipient.username
                            );

                            return item;
                        })
                        .toList();

        return ResponseEntity.ok(result);
    }


    // ---------------------------------------------------------
    // HELPERS
    // ---------------------------------------------------------

    private UserEntity currentUser(Authentication authentication) {
        if (authentication == null) {
            return null;
        }

        return userRepository
                .findByUsername(authentication.getName())
                .orElse(null);
    }

    private Map<String, Object> notificationView(
            NotificationEntity notification
    ) {
        Map<String, Object> result = new LinkedHashMap<>();

        result.put("id", notification.id);
        result.put("title", notification.title);
        result.put("message", notification.message);
        result.put("type", notification.type);
        result.put("read", notification.read);
        result.put("sender",
                notification.sender == null
                        ? null
                        : notification.sender.username);
        result.put("createdAt", notification.createdAt);

        return result;
    }
}
