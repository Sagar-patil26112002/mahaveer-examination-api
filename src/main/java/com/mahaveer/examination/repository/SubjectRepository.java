package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.SubjectEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;

public interface SubjectRepository extends JpaRepository<SubjectEntity, Long> {
    List<SubjectEntity> findByOwnerInstituteIdIsNullOrderByNameAsc();
    List<SubjectEntity> findByOwnerInstituteIdIsNullAndActiveTrueOrderByNameAsc();
    List<SubjectEntity> findByOwnerInstituteIdOrderByInstituteDisplayNameAsc(Long instituteId);
    List<SubjectEntity> findByOwnerInstituteIdAndActiveTrueOrderByInstituteDisplayNameAsc(Long instituteId);
    Optional<SubjectEntity> findByOwnerInstituteIdIsNullAndNameIgnoreCase(String name);
    Optional<SubjectEntity> findByOwnerInstituteIdAndInstituteNormalizedName(Long instituteId, String name);
}
