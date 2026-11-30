package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.InstituteFacultyEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface InstituteFacultyRepository extends JpaRepository<InstituteFacultyEntity, Long> {
    List<InstituteFacultyEntity> findByInstituteIdAndStatus(Long instituteId, String status);
    List<InstituteFacultyEntity> findByUserIdAndStatus(Long userId, String status);
    Optional<InstituteFacultyEntity> findFirstByUserIdAndStatus(Long userId, String status);
    boolean existsByInstituteIdAndUserIdAndStatus(Long instituteId, Long userId, String status);
}
