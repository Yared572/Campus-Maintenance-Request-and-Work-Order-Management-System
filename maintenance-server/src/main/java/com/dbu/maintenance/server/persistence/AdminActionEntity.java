package com.dbu.maintenance.server.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "admin_action_history")
public class AdminActionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false)
    public UserEntity actor;

    @Column(nullable = false, length = 32)
    public String resourceType;

    @Column(nullable = false, length = 240)
    public String actionLabel;

    @Column(nullable = false)
    public Long resourceId;

    @Lob
    @Column(columnDefinition = "LONGTEXT")
    public String beforeState;

    @Lob
    @Column(nullable = false, columnDefinition = "LONGTEXT")
    public String afterState;

    @Column(nullable = false)
    public boolean undone;

    @Column(nullable = false)
    public boolean redoAvailable = true;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();
}
