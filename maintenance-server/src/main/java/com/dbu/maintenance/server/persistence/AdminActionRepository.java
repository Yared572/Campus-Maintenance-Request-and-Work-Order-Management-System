package com.dbu.maintenance.server.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdminActionRepository extends JpaRepository<AdminActionEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AdminActionEntity a where a.actor.id = :actorId and a.undone = false order by a.id desc")
    List<AdminActionEntity> latestUndo(@Param("actorId") Long actorId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AdminActionEntity a where a.actor.id = :actorId and a.undone = true and a.redoAvailable = true order by a.id asc")
    List<AdminActionEntity> latestRedo(@Param("actorId") Long actorId, Pageable pageable);

    @Modifying
    @Query("update AdminActionEntity a set a.redoAvailable = false where a.actor.id = :actorId and a.undone = true and a.redoAvailable = true")
    int invalidateRedo(@Param("actorId") Long actorId);
}
