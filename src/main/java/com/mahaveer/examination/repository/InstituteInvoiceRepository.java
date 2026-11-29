package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.InstituteInvoiceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface InstituteInvoiceRepository extends JpaRepository<InstituteInvoiceEntity, Long> {
    List<InstituteInvoiceEntity> findByInstituteIdOrderByIssuedAtDesc(Long instituteId);
    Optional<InstituteInvoiceEntity> findByInvoiceNumber(String invoiceNumber);
}
