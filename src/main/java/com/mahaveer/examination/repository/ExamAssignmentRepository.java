package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.ExamAssignmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ExamAssignmentRepository extends JpaRepository<ExamAssignmentEntity, Long> {
    List<ExamAssignmentEntity> findByTestIdAndInstituteId(Long testId, Long instituteId);
    List<ExamAssignmentEntity> findByTestId(Long testId);
}
