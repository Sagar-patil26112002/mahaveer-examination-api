package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.PaymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<PaymentEntity, Long> {
    Optional<PaymentEntity> findByGatewayRef(String gatewayRef);
}
