
package com.dbu.maintenance.server.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "system_settings")
public class SystemSettingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 150)
    public String settingKey;

    @Column(length = 4000)
    public String settingValue;

    @Column(length = 1000)
    public String description;

    @ManyToOne
    public UserEntity updatedBy;

    public Instant updatedAt = Instant.now();

    protected SystemSettingEntity() {}

    public SystemSettingEntity(
            String settingKey,
            String settingValue,
            String description,
            UserEntity updatedBy
    ) {
        this.settingKey = settingKey;
        this.settingValue = settingValue;
        this.description = description;
        this.updatedBy = updatedBy;
    }
}
