
package com.dbu.maintenance.server.persistence;

import com.dbu.maintenance.domain.enums.PriorityLevel;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "maintenance_categories")
public class CategoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 120)
    public String name;

    @Column(length = 2000)
    public String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public PriorityLevel defaultPriority = PriorityLevel.NORMAL;

    @Column(nullable = false)
    public boolean active = true;

    public Instant createdAt = Instant.now();

    public Instant updatedAt = Instant.now();

    protected CategoryEntity() {}

    public CategoryEntity(
            String name,
            String description,
            PriorityLevel defaultPriority,
            boolean active
    ) {
        this.name = name;
        this.description = description;
        this.defaultPriority = defaultPriority == null
                ? PriorityLevel.NORMAL
                : defaultPriority;
        this.active = active;
    }
}
