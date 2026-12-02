package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.PaymentEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<PaymentEntity, Long> {
    Optional<PaymentEntity> findByGatewayRef(String gatewayRef);

    interface RevenueAmount {
        String getPayerType();
        Instant getCreatedAt();
        BigDecimal getAmountInr();
    }

    @Query("""
            select p.payerType as payerType, p.createdAt as createdAt, p.amountInr as amountInr
            from PaymentEntity p
            where p.createdAt >= :start and p.createdAt < :end and p.status in ('SUCCESS', 'PAID')
              and ((p.payerType = 'INSTITUTE' and p.invoiceId is not null)
                or (p.payerType = 'EXTERNAL_STUDENT' and p.externalOrderId is not null))
            """)
    List<RevenueAmount> findRevenueAmounts(Instant start, Instant end);
}
