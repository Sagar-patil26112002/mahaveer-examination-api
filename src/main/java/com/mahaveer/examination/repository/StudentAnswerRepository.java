package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.StudentAnswerEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StudentAnswerRepository extends JpaRepository<StudentAnswerEntity, Long> {
    List<StudentAnswerEntity> findByAttemptId(Long attemptId);
}
