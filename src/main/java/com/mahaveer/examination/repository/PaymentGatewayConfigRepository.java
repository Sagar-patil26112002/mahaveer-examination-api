package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.PaymentGatewayConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PaymentGatewayConfigRepository extends JpaRepository<PaymentGatewayConfigEntity, Long> {
    Optional<PaymentGatewayConfigEntity> findFirstByOrderByIdAsc();
}
