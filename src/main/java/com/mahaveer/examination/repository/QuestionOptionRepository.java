package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.QuestionOptionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface QuestionOptionRepository extends JpaRepository<QuestionOptionEntity, Long> {
    List<QuestionOptionEntity> findByQuestionIdOrderByOptionKeyAsc(Long questionId);
}
