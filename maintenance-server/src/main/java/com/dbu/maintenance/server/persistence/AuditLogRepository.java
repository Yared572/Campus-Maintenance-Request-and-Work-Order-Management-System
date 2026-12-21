
package com.dbu.maintenance.server.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AuditLogRepository
        extends JpaRepository<AuditLogEntity, Long> {

    List<AuditLogEntity> findTop500ByOrderByCreatedAtDesc();
}
