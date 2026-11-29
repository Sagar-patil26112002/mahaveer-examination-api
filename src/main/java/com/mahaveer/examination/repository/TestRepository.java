package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.TestEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TestRepository extends JpaRepository<TestEntity, Long> {
}
