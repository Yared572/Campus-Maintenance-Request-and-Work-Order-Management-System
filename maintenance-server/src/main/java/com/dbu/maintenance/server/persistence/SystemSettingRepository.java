
package com.dbu.maintenance.server.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SystemSettingRepository
        extends JpaRepository<SystemSettingEntity, Long> {

    Optional<SystemSettingEntity> findBySettingKey(String settingKey);
}
