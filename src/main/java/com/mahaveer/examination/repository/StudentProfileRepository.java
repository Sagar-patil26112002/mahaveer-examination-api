package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.StudentProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentProfileRepository extends JpaRepository<StudentProfileEntity, Long> {
}
