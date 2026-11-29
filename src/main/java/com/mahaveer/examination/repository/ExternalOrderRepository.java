package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.ExternalOrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ExternalOrderRepository extends JpaRepository<ExternalOrderEntity, Long> {
    List<ExternalOrderEntity> findByUserIdOrderByCreatedAtDesc(Long userId);
    Optional<ExternalOrderEntity> findByOrderNumber(String orderNumber);
}
