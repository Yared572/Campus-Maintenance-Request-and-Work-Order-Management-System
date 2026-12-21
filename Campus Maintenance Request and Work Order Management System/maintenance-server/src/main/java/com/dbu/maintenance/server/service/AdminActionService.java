package com.dbu.maintenance.server.service;

import com.dbu.maintenance.domain.enums.RequestStatus;
import com.dbu.maintenance.domain.enums.TechnicianAvailability;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.server.persistence.AdminActionEntity;
import com.dbu.maintenance.server.persistence.AdminActionRepository;
import com.dbu.maintenance.server.persistence.HistoryEntity;
import com.dbu.maintenance.server.persistence.HistoryRepository;
import com.dbu.maintenance.server.persistence.NotificationEntity;
import com.dbu.maintenance.server.persistence.NotificationRepository;
import com.dbu.maintenance.server.persistence.RequestEntity;
import com.dbu.maintenance.server.persistence.RequestRepository;
import com.dbu.maintenance.server.persistence.UserEntity;
import com.dbu.maintenance.server.persistence.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class AdminActionService {
    private static final List<RequestStatus> ACTIVE_STATUSES = List.of(
            RequestStatus.ASSIGNED, RequestStatus.ACCEPTED, RequestStatus.IN_PROGRESS,
            RequestStatus.ON_HOLD, RequestStatus.PENDING_VERIFICATION, RequestStatus.REOPENED);

    private final AdminActionRepository actions;
    private final RequestRepository requests;
    private final UserRepository users;
    private final HistoryRepository history;
    private final NotificationRepository notifications;
    private final ObjectMapper mapper;

    public AdminActionService(AdminActionRepository actions, RequestRepository requests, UserRepository users,
            HistoryRepository history, NotificationRepository notifications, ObjectMapper mapper) {
        this.actions = actions;
        this.requests = requests;
        this.users = users;
        this.history = history;
        this.notifications = notifications;
        this.mapper = mapper;
    }

    public String requestState(RequestEntity request) {
        return write(new RequestState(request.status, request.technician == null ? null : request.technician.id,
                request.instructions, request.reviewNote, request.rejectionReason, request.archived));
    }

    public String userState(UserEntity user) {
        return write(new UserState(user.active, user.passwordHash));
    }

    public String notificationState(Instant readAt, Instant deletedAt) {
        return write(new NotificationState(readAt != null, deletedAt != null));
    }

    public void recordRequest(String actorUsername, String label, String beforeState, RequestEntity after) {
        UserEntity actor = adminActor(actorUsername);
        record(actor, "REQUEST", label, after.id, beforeState, requestState(after));
    }

    public void recordUser(String actorUsername, String label, String beforeState, UserEntity after) {
        UserEntity actor = adminActor(actorUsername);
        record(actor, "USER", label, after.id, beforeState, userState(after));
    }

    public void recordNotification(String actorUsername, String label, Long notificationId,
            String beforeState, Instant afterReadAt, Instant afterDeletedAt) {
        UserEntity actor = adminActor(actorUsername);
        record(actor, "NOTIFICATION", label, notificationId, beforeState,
                notificationState(afterReadAt, afterDeletedAt));
    }

    public Map<String, Object> deactivateTechnician(String actorUsername, long technicianId) {
        adminActor(actorUsername);
        UserEntity technician = users.findByIdForUpdate(technicianId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
        if (technician.role != UserRole.TECHNICIAN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected account is not a technician");
        }
        if (!technician.active) {
            throw conflict("This technician account is already deleted");
        }
        boolean hasActiveWork = requests.findByTechnicianUsernameOrderByCreatedAtDesc(technician.username).stream()
                .anyMatch(request -> !request.archived && ACTIVE_STATUSES.contains(request.status));
        if (hasActiveWork) {
            throw conflict("This technician has active work. Reassign or complete it before deleting the account.");
        }

        String before = userState(technician);
        technician.active = false;
        users.save(technician);
        recordUser(actorUsername, "Deleted technician " + technician.username, before, technician);
        return Map.of("id", technician.id, "active", false);
    }

    public Map<String, Object> availability(String actorUsername) {
        UserEntity actor = adminActor(actorUsername);
        AdminActionEntity undo = latest(actions.latestUndo(actor.id, PageRequest.of(0, 1)));
        AdminActionEntity redo = latest(actions.latestRedo(actor.id, PageRequest.of(0, 1)));
        return Map.of("canUndo", undo != null, "undoLabel", undo == null ? "" : undo.actionLabel,
                "canRedo", redo != null, "redoLabel", redo == null ? "" : redo.actionLabel);
    }

    public Map<String, Object> undo(String actorUsername) {
        UserEntity actor = adminActor(actorUsername);
        AdminActionEntity action = latest(actions.latestUndo(actor.id, PageRequest.of(0, 1)));
        if (action == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "There is no admin action to undo");
        }
        boolean requiresReauthentication = apply(action, true, actor);
        action.undone = true;
        action.redoAvailable = true;
        return Map.of("message", "Undid: " + action.actionLabel,
                "requiresReauthentication", requiresReauthentication);
    }

    public Map<String, Object> redo(String actorUsername) {
        UserEntity actor = adminActor(actorUsername);
        AdminActionEntity action = latest(actions.latestRedo(actor.id, PageRequest.of(0, 1)));
        if (action == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "There is no admin action to redo");
        }
        boolean requiresReauthentication = apply(action, false, actor);
        action.undone = false;
        action.redoAvailable = true;
        return Map.of("message", "Redid: " + action.actionLabel,
                "requiresReauthentication", requiresReauthentication);
    }

    private void record(UserEntity actor, String resourceType, String label, Long resourceId,
            String beforeState, String afterState) {
        actions.invalidateRedo(actor.id);
        AdminActionEntity action = new AdminActionEntity();
        action.actor = actor;
        action.resourceType = resourceType;
        action.actionLabel = label;
        action.resourceId = resourceId;
        action.beforeState = beforeState;
        action.afterState = afterState;
        actions.save(action);
    }

    private boolean apply(AdminActionEntity action, boolean undo, UserEntity actor) {
        switch (action.resourceType) {
            case "REQUEST" -> {
                applyRequest(action, undo, actor);
                return false;
            }
            case "USER" -> {
                return applyUser(action, undo, actor);
            }
            case "NOTIFICATION" -> {
                applyNotification(action, undo);
                return false;
            }
            default -> throw new ResponseStatusException(HttpStatus.CONFLICT, "This action cannot be undone");
        }
    }

    private void applyRequest(AdminActionEntity action, boolean undo, UserEntity actor) {
        RequestEntity request = requests.findById(action.resourceId)
                .orElseThrow(() -> conflict("The request no longer exists"));
        RequestState before = read(action.beforeState, RequestState.class);
        RequestState after = read(action.afterState, RequestState.class);
        RequestState expected = undo ? after : before == null ? after.withArchived(true) : before;
        RequestState target = undo ? before : after;
        if (!Objects.equals(requestStateValue(request), expected)) {
            throw conflict("The request changed after this action. Undo newer changes first.");
        }

        Long previousTechnicianId = request.technician == null ? null : request.technician.id;
        if (target == null) {
            request.archived = true;
        } else {
            request.status = target.status();
            request.technician = target.technicianId() == null ? null : users.findById(target.technicianId())
                    .orElseThrow(() -> conflict("The technician for this action no longer exists"));
            request.instructions = target.instructions();
            request.reviewNote = target.reviewNote();
            request.rejectionReason = target.rejectionReason();
            request.archived = target.archived();
        }
        request.updatedAt = Instant.now();
        requests.saveAndFlush(request);
        refreshAvailability(previousTechnicianId);
        refreshAvailability(request.technician == null ? null : request.technician.id);
        history.save(new HistoryEntity(request, actor, request.status,
                (undo ? "Undo: " : "Redo: ") + action.actionLabel));
        notifyPeople(request, actor, (undo ? "Undo: " : "Redo: ") + action.actionLabel);
    }

    private boolean applyUser(AdminActionEntity action, boolean undo, UserEntity actor) {
        UserEntity user = users.findById(action.resourceId)
                .orElseThrow(() -> conflict("The technician account no longer exists"));
        UserState before = read(action.beforeState, UserState.class);
        UserState after = read(action.afterState, UserState.class);
        UserState expected = undo ? after : before == null ? after.withActive(false) : before;
        UserState target = undo ? before : after;
        if (!Objects.equals(userStateValue(user), expected)) {
            throw conflict("The account changed after this action. Undo newer changes first.");
        }
        if (undo && before == null && requests.findByTechnicianUsernameOrderByCreatedAtDesc(user.username).stream()
                .anyMatch(request -> !request.archived && ACTIVE_STATUSES.contains(request.status))) {
            throw conflict("This technician has active work and cannot be deactivated yet");
        }
        if (target == null) {
            user.active = false;
        } else {
            user.active = target.active();
            user.passwordHash = target.passwordHash();
        }
        users.save(user);
        return Objects.equals(user.id, actor.id)
                && !Objects.equals(expected.passwordHash(), target == null ? user.passwordHash : target.passwordHash());
    }

    private void applyNotification(AdminActionEntity action, boolean undo) {
        var notification = notifications.findById(action.resourceId)
                .orElseThrow(() -> conflict("The notification no longer exists"));
        NotificationState before = read(action.beforeState, NotificationState.class);
        NotificationState after = read(action.afterState, NotificationState.class);
        NotificationState expected = undo ? after : before;
        NotificationState target = undo ? before : after;
        if (!Objects.equals(new NotificationState(notification.readAt != null, notification.deletedAt != null), expected)) {
            throw conflict("The notification changed after this action. Undo newer changes first.");
        }
        notification.readAt = target != null && target.read() ? Instant.now() : null;
        notification.deletedAt = target != null && target.deleted() ? Instant.now() : null;
        notifications.save(notification);
    }

    private void refreshAvailability(Long technicianId) {
        if (technicianId == null) {
            return;
        }
        UserEntity technician = users.findById(technicianId).orElse(null);
        if (technician == null || technician.role != UserRole.TECHNICIAN) {
            return;
        }
        boolean hasWork = requests.findByTechnicianUsernameOrderByCreatedAtDesc(technician.username).stream()
                .anyMatch(request -> !request.archived && ACTIVE_STATUSES.contains(request.status));
        if (technician.availability != TechnicianAvailability.UNAVAILABLE) {
            technician.availability = hasWork ? TechnicianAvailability.BUSY : TechnicianAvailability.AVAILABLE;
            users.save(technician);
        }
    }

    private void notifyPeople(RequestEntity request, UserEntity actor, String message) {
        notifications.save(new NotificationEntity(request.requester, request, "Request updated",
                request.requestNumber + " was changed by admin undo/redo."));
        if (request.technician != null && !Objects.equals(request.technician.id, actor.id)) {
            notifications.save(new NotificationEntity(request.technician, request, "Work order updated", message));
        }
    }

    private RequestState requestStateValue(RequestEntity request) {
        return new RequestState(request.status, request.technician == null ? null : request.technician.id,
                request.instructions, request.reviewNote, request.rejectionReason, request.archived);
    }

    private UserState userStateValue(UserEntity user) {
        return new UserState(user.active, user.passwordHash);
    }

    private UserEntity adminActor(String username) {
        UserEntity actor = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Admin account not found"));
        if (actor.role != UserRole.ADMIN || !actor.active) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator role required");
        }
        return actor;
    }

    private AdminActionEntity latest(List<AdminActionEntity> found) {
        return found.isEmpty() ? null : found.getFirst();
    }

    private String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not store undo information", exception);
        }
    }

    private <T> T read(String value, Class<T> type) {
        if (value == null) {
            return null;
        }
        try {
            return mapper.readValue(value, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not read undo information", exception);
        }
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private record RequestState(RequestStatus status, Long technicianId, String instructions,
            String reviewNote, String rejectionReason, boolean archived) {
        RequestState withArchived(boolean value) {
            return new RequestState(status, technicianId, instructions, reviewNote, rejectionReason, value);
        }
    }

    private record UserState(boolean active, String passwordHash) {
        UserState withActive(boolean value) {
            return new UserState(value, passwordHash);
        }
    }

    private record NotificationState(boolean read, boolean deleted) {
    }
}
