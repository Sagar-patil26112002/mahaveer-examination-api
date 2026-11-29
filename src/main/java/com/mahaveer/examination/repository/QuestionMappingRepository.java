package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.QuestionMappingEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface QuestionMappingRepository extends JpaRepository<QuestionMappingEntity, Long> {
    List<QuestionMappingEntity> findByQuestionId(Long questionId);
}
