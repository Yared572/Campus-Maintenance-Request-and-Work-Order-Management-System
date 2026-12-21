
package com.dbu.maintenance.server.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CategoryRepository
        extends JpaRepository<CategoryEntity, Long> {

    boolean existsByNameIgnoreCase(String name);

    List<CategoryEntity> findByActiveTrueOrderByNameAsc();
}
