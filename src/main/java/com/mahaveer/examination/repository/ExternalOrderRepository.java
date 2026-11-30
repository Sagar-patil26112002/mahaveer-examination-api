package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.ExternalOrderEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import java.util.List;
import java.util.Optional;

public interface ExternalOrderRepository extends JpaRepository<ExternalOrderEntity, Long> {
    List<ExternalOrderEntity> findByUserIdOrderByCreatedAtDesc(Long userId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ExternalOrderEntity> findForUpdateByOrderNumber(String orderNumber);
    Optional<ExternalOrderEntity> findByOrderNumber(String orderNumber);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ExternalOrderEntity> findForUpdateByGatewayOrderId(String gatewayOrderId);
}
