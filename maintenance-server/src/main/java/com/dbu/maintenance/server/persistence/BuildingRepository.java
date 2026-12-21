package com.dbu.maintenance.server.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BuildingRepository
        extends JpaRepository<BuildingEntity, Long> {

    boolean existsByNameIgnoreCase(String name);

    boolean existsByBuildingNumberIgnoreCase(String buildingNumber);

    boolean existsByBuildingNumberIgnoreCaseAndIdNot(
            String buildingNumber,
            Long id
    );

    List<BuildingEntity> findByActiveTrueOrderByNameAsc();
}
