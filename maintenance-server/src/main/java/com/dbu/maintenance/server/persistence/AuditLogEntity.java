
package com.dbu.maintenance.server.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "audit_logs")
public class AuditLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne
    public UserEntity actor;

    @Column(nullable = false, length = 100)
    public String action;

    @Column(nullable = false, length = 100)
    public String entityType;

    public Long entityId;

    @Column(length = 4000)
    public String details;

    public Instant createdAt = Instant.now();

    protected AuditLogEntity() {}

    public AuditLogEntity(
            UserEntity actor,
            String action,
            String entityType,
            Long entityId,
            String details
    ) {
        this.actor = actor;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.details = details;
    }
}
