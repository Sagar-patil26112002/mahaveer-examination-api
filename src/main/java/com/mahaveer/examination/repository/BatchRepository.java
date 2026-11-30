package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.BatchEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BatchRepository extends JpaRepository<BatchEntity, Long> {
    List<BatchEntity> findByInstituteIdAndIsArchivedFalse(Long instituteId);
    boolean existsByIdAndInstituteId(Long id, Long instituteId);
}
