package com.dbu.maintenance.server.persistence;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface HistoryRepository extends JpaRepository<HistoryEntity,Long>{List<HistoryEntity> findByRequestIdOrderByCreatedAtAsc(Long id);}
