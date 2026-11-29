package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.BatchStudentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BatchStudentRepository extends JpaRepository<BatchStudentEntity, Long> {
    boolean existsByBatchIdAndEnrollmentId(Long batchId, Long enrollmentId);
    List<BatchStudentEntity> findByEnrollmentIdAndStatus(Long enrollmentId, String status);
}
