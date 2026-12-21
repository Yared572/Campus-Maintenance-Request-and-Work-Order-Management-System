
package com.dbu.maintenance.server.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "campus_buildings")
public class BuildingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = true, unique = true, length = 50)
    public String buildingNumber;

    @Column(nullable = false, unique = true, length = 150)
    public String name;

    @Column(length = 255)
    public String location;

    @Column(length = 2000)
    public String description;

    @Column(nullable = false)
    public boolean active = true;

    public Instant createdAt = Instant.now();

    public Instant updatedAt = Instant.now();

    protected BuildingEntity() {}

    public BuildingEntity(
            String buildingNumber,
            String name,
            String location,
            String description,
            boolean active
    ) {
        this.buildingNumber = buildingNumber;
        this.name = name;
        this.location = location;
        this.description = description;
        this.active = active;
    }
}
