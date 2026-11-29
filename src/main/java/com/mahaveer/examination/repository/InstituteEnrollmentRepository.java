package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.InstituteEnrollmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface InstituteEnrollmentRepository extends JpaRepository<InstituteEnrollmentEntity, Long> {
    List<InstituteEnrollmentEntity> findByInstituteIdAndStatus(Long instituteId, String status);
    Optional<InstituteEnrollmentEntity> findByInstituteIdAndUserIdAndAcademicYear(Long instituteId, Long userId, String academicYear);
    List<InstituteEnrollmentEntity> findByUserIdAndStatus(Long userId, String status);
    long countByInstituteIdAndStatus(Long instituteId, String status);
}
