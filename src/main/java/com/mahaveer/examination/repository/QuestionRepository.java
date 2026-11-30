package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.QuestionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface QuestionRepository extends JpaRepository<QuestionEntity, Long> {
    List<QuestionEntity> findByQaStatusOrderByIdDesc(String qaStatus);
    List<QuestionEntity> findByQaStatusAndPracticeOnlyTrueOrderByIdDesc(String qaStatus);
    boolean existsByCodeIgnoreCase(String code);
}
