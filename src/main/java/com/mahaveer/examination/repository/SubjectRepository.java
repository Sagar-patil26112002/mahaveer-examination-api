package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.SubjectEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;

public interface SubjectRepository extends JpaRepository<SubjectEntity, Long> {
    List<SubjectEntity> findAllByOrderByNameAsc();
    List<SubjectEntity> findByActiveTrueOrderByNameAsc();
    Optional<SubjectEntity> findByNameIgnoreCase(String name);
}
