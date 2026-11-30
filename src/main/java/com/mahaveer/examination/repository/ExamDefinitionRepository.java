package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.ExamDefinitionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ExamDefinitionRepository extends JpaRepository<ExamDefinitionEntity, Long> {
    List<ExamDefinitionEntity> findByIsActiveTrueOrderByIdAsc();
    boolean existsByCodeIgnoreCaseAndIsActiveTrue(String code);
    boolean existsByCodeIgnoreCase(String code);
}
