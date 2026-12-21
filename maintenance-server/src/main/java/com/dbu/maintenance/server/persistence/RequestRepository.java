package com.dbu.maintenance.server.persistence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.*;
public interface RequestRepository extends JpaRepository<RequestEntity,Long>{
 @Lock(LockModeType.PESSIMISTIC_WRITE)
 @Query("select r from RequestEntity r where r.id = :id and r.archived = false")
 Optional<RequestEntity> findByIdForUpdate(@Param("id") Long id);
 Optional<RequestEntity> findByIdAndArchivedFalse(Long id);
 List<RequestEntity> findAllByArchivedFalseOrderByCreatedAtDesc();
 List<RequestEntity> findByRequesterUsernameOrderByCreatedAtDesc(String username);
 List<RequestEntity> findByTechnicianUsernameOrderByCreatedAtDesc(String username);
 List<RequestEntity> findAllByOrderByCreatedAtDesc();
}
