package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.ExamEntitlementEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ExamEntitlementRepository extends JpaRepository<ExamEntitlementEntity, Long> {
    Optional<ExamEntitlementEntity> findFirstByUserIdAndTestIdAndStatus(Long userId, Long testId, String status);
    Optional<ExamEntitlementEntity> findFirstByUserIdAndExamCodeAndStatus(Long userId, String examCode, String status);
    List<ExamEntitlementEntity> findByUserIdAndStatus(Long userId, String status);
}
