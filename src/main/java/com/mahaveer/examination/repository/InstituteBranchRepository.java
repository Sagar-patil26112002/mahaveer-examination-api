package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.InstituteBranchEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface InstituteBranchRepository extends JpaRepository<InstituteBranchEntity, Long> {
    List<InstituteBranchEntity> findByInstituteId(Long instituteId);
}
