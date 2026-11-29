package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.TestAttemptEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TestAttemptRepository extends JpaRepository<TestAttemptEntity, Long> {
    long countByUserIdAndTestId(Long userId, Long testId);
    List<TestAttemptEntity> findByUserIdOrderByStartedAtDesc(Long userId);
}
