package com.dbu.maintenance.server.controller;

import com.dbu.maintenance.server.service.MaintenanceService;
import com.dbu.maintenance.server.service.AccountService;
import com.dbu.maintenance.server.service.AdminActionService;
import com.dbu.maintenance.application.dto.Requests.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class ApiController {
    private final MaintenanceService service;
    private final AccountService accounts;
    private final AdminActionService adminActions;

    @Autowired
    public ApiController(MaintenanceService s, AccountService accounts, AdminActionService adminActions) {
        service = s;
        this.accounts = accounts;
        this.adminActions = adminActions;
    }

    public ApiController(MaintenanceService s, AccountService accounts) {
        this(s, accounts, null);
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @PostMapping("/auth/register")
    public Map<String, Object> register(@RequestBody RegisterUser r) {
        return accounts.register(r);
    }

    @PostMapping("/admin/technicians")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> createTechnician(@RequestBody CreateTechnician request, Authentication authentication) {
        return accounts.createTechnician(request, authentication.getName());
    }

    @PutMapping("/admin/technicians/{id}/password")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, String> resetTechnicianPassword(@PathVariable("id") long id, @RequestBody AdminPasswordReset request,
            Authentication authentication) {
        return accounts.resetTechnicianPassword(id, request, authentication.getName());
    }

    @DeleteMapping("/admin/technicians/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> deleteTechnician(@PathVariable("id") long id, Authentication authentication) {
        return adminActions.deactivateTechnician(authentication.getName(), id);
    }

    @GetMapping("/admin/undo-redo")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> undoRedoStatus(Authentication authentication) {
        return adminActions.availability(authentication.getName());
    }

    @PostMapping("/admin/undo")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> undo(Authentication authentication) {
        return adminActions.undo(authentication.getName());
    }

    @PostMapping("/admin/redo")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> redo(Authentication authentication) {
        return adminActions.redo(authentication.getName());
    }

    @DeleteMapping("/admin/requests/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> deleteRequest(@PathVariable("id") long id, Authentication authentication) {
        return service.archiveRequest(id, authentication.getName());
    }

    @DeleteMapping("/requests/{id}")
    public Map<String, Object> deleteOwnedRequest(@PathVariable("id") long id, Authentication authentication) {
        return service.archiveRequest(id, authentication.getName());
    }

    @PostMapping("/auth/password")
    public Map<String, String> changePassword(@RequestBody PasswordChange request, Authentication authentication) {
        accounts.changePassword(authentication.getName(), request);
        return Map.of("message", "Password changed successfully");
    }

    @PostMapping("/auth/password-reset/request")
    public Map<String, String> requestPasswordReset(@RequestBody PasswordResetRequest request) {
        accounts.requestPasswordReset(request);
        return Map.of("message", "If that username belongs to an account, a reset code has been issued. For local development, check the server console.");
    }

    @PostMapping("/auth/password-reset/confirm")
    public Map<String, String> confirmPasswordReset(@RequestBody PasswordResetConfirm request) {
        accounts.confirmPasswordReset(request);
        return Map.of("message", "Password reset successfully. You can now sign in with your new password.");
    }

    @GetMapping("/auth/me")
    public Map<String, Object> me(Authentication a) {
        var u = accounts.user(a.getName());
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("username", u.username);
        profile.put("fullName", u.fullName);
        profile.put("role", u.role);
        return profile;
    }

    @GetMapping("/notifications")
    public List<Map<String, Object>> notifications(Authentication a) {
        return service.notifications(a.getName());
    }

    @PostMapping("/notifications/{id}/read")
    public Map<String, Object> markNotificationRead(@PathVariable("id") long id, Authentication a) {
        return service.markNotificationRead(id, a.getName());
    }

    @DeleteMapping("/notifications/{id}")
    public Map<String, Object> deleteNotification(@PathVariable("id") long id, Authentication a) {
        return service.deleteNotification(id, a.getName());
    }

    @GetMapping("/requests")
    public List<Map<String, Object>> list(Authentication a) {
        return service.list(a.getName());
    }

    @PostMapping("/requests")
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN','TECHNICIAN')")
    public Map<String, Object> create(@RequestBody CreateRequest r, Authentication a) {
        return service.create(r, a.getName());
    }

    @PostMapping("/requests/duplicates")
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN','TECHNICIAN')")
    public List<Map<String, Object>> duplicates(@RequestBody DuplicateCheck r, Authentication a) {
        return service.duplicates(r, a.getName());
    }

    @PostMapping(value = "/requests/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN','TECHNICIAN')")
    public List<Map<String, Object>> uploadPhotos(@PathVariable("id") long id, @RequestParam("files") List<MultipartFile> files, Authentication a) {
        return service.uploadPhotos(id, a.getName(), files);
    }

    @GetMapping("/requests/{id}/photos")
    public List<Map<String, Object>> photos(@PathVariable("id") long id, Authentication a) {
        return service.photoList(id, a.getName());
    }

    @GetMapping("/requests/{id}/photos/{photoId}")
    public ResponseEntity<byte[]> photo(@PathVariable("id") long id, @PathVariable("photoId") long photoId, Authentication a) {
        var photo = service.photo(id, photoId, a.getName());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(photo.contentType)).body(photo.data);
    }

    @GetMapping("/requests/{id}")
    public Map<String, Object> get(@PathVariable("id") long id, Authentication a) {
        return service.get(id, a.getName());
    }

    @GetMapping("/requests/{id}/history")
    public List<Map<String, Object>> history(@PathVariable("id") long id, Authentication a) {
        return service.history(id, a.getName());
    }

    @PostMapping("/requests/{id}/review-decision")
    @PreAuthorize("hasAnyRole('SUPERVISOR','ADMIN')")
    public Map<String, Object> reviewDecision(@PathVariable("id") long id, @RequestBody ReviewDecision d, Authentication a) {
        return service.reviewDecision(id, a.getName(), d);
    }

    @PostMapping("/requests/{id}/information")
    @PreAuthorize("hasAnyRole('STUDENT','STAFF','ADMIN','TECHNICIAN')")
    public Map<String, Object> submitInformation(@PathVariable("id") long id, @RequestBody AdditionalInformation info, Authentication a) {
        return service.submitInformation(id, a.getName(), info);
    }

    @PostMapping("/requests/{id}/assign")
    @PreAuthorize("hasAnyRole('SUPERVISOR','ADMIN')")
    public Map<String, Object> assign(@PathVariable("id") long id, @RequestBody Assignment d, Authentication a) {
        return service.assign(id, a.getName(), d);
    }

    @PostMapping("/requests/{id}/progress")
    public Map<String, Object> progress(@PathVariable("id") long id, @RequestParam("action") String action,
            @RequestBody(required = false) Note n, Authentication a) {
        return service.progress(id, a.getName(), action, n == null ? null : n.text());
    }

    @PostMapping("/requests/{id}/verify")
    @PreAuthorize("hasAnyRole('SUPERVISOR','ADMIN')")
    public Map<String, Object> verify(@PathVariable("id") long id, @RequestBody Decision d, Authentication a) {
        return service.verify(id, a.getName(), d);
    }

    @GetMapping("/technicians")
    @PreAuthorize("hasAnyRole('SUPERVISOR','ADMIN')")
    public List<Map<String, Object>> technicians() {
        return service.technicians();
    }

    @GetMapping("/reports/summary")
    @PreAuthorize("hasAnyRole('SUPERVISOR','ADMIN')")
    public Map<String, Object> report() {
        return service.report();
    }
}
