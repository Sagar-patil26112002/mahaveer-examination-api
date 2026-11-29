package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.TestQuestionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TestQuestionRepository extends JpaRepository<TestQuestionEntity, Long> {
    List<TestQuestionEntity> findByTestIdOrderBySortOrderAsc(Long testId);
}
