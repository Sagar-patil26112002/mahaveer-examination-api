package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.QuestionEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import java.util.List;
import java.util.Optional;

public interface QuestionRepository extends JpaRepository<QuestionEntity, Long> {
    List<QuestionEntity> findByQaStatusOrderByIdDesc(String qaStatus);
    List<QuestionEntity> findByCreatedByUserIdOrderByIdDesc(Long userId);
    List<QuestionEntity> findByOwnerInstituteIdOrderByIdDesc(Long instituteId);
    List<QuestionEntity> findByOwnerInstituteIdAndQaStatusOrderByIdDesc(Long instituteId, String qaStatus);
    List<QuestionEntity> findByOwnerInstituteIdIsNullOrderByIdDesc();
    List<QuestionEntity> findByOwnerInstituteIdIsNullAndQaStatusOrderByIdDesc(String qaStatus);
    List<QuestionEntity> findByOwnerInstituteIdIsNullAndQaStatusAndPracticeOnlyTrueOrderByIdDesc(String qaStatus);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<QuestionEntity> findForUpdateById(Long id);
    List<QuestionEntity> findByQaStatusAndPracticeOnlyTrueOrderByIdDesc(String qaStatus);
    boolean existsByCodeIgnoreCase(String code);
}
