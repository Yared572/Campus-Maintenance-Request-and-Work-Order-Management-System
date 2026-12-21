package com.dbu.maintenance.server.persistence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.dbu.maintenance.domain.enums.UserRole;
import jakarta.persistence.LockModeType;
import java.util.*;
public interface UserRepository extends JpaRepository<UserEntity,Long>{
 @Lock(LockModeType.PESSIMISTIC_WRITE)
 @Query("select u from UserEntity u where u.id = :id")
 Optional<UserEntity> findByIdForUpdate(@Param("id") Long id);
 Optional<UserEntity> findByUsername(String username);
 boolean existsByUsername(String username);
 boolean existsByUniversityId(String universityId);
 List<UserEntity> findByRoleAndActiveTrue(UserRole role);
}
