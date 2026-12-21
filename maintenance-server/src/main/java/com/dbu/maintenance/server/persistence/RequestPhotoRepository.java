package com.dbu.maintenance.server.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RequestPhotoRepository extends JpaRepository<RequestPhotoEntity, Long> {
    List<RequestPhotoEntity> findByRequestIdOrderByIdAsc(Long requestId);
}
