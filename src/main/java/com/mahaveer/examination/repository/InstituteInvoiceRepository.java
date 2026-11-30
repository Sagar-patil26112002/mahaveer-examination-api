package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.InstituteInvoiceEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import java.util.List;
import java.util.Optional;

public interface InstituteInvoiceRepository extends JpaRepository<InstituteInvoiceEntity, Long> {
    List<InstituteInvoiceEntity> findByInstituteIdOrderByIssuedAtDesc(Long instituteId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<InstituteInvoiceEntity> findForUpdateByInvoiceNumber(String invoiceNumber);
    Optional<InstituteInvoiceEntity> findByInvoiceNumber(String invoiceNumber);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<InstituteInvoiceEntity> findForUpdateByGatewayOrderId(String gatewayOrderId);
}
