package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.TestAttemptEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TestAttemptRepository extends JpaRepository<TestAttemptEntity, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    java.util.Optional<TestAttemptEntity> findForUpdateById(Long id);
    long countByUserIdAndTestId(Long userId, Long testId);
    List<TestAttemptEntity> findByUserIdOrderByStartedAtDesc(Long userId);
}
