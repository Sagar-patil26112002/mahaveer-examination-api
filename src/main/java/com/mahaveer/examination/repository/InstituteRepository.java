package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.InstituteEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface InstituteRepository extends JpaRepository<InstituteEntity, Long> {
    List<InstituteEntity> findByStatusOrderByCreatedAtDesc(String status);
    List<InstituteEntity> findByPrimaryAdminUserIdAndStatus(Long userId, String status);
    Optional<InstituteEntity> findFirstByPrimaryAdminUserId(Long primaryAdminUserId);
}
