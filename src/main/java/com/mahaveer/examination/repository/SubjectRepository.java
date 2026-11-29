package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.SubjectEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SubjectRepository extends JpaRepository<SubjectEntity, Long> {
    Optional<SubjectEntity> findByNameIgnoreCase(String name);
}
