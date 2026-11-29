package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.ExternalCustomerProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExternalCustomerProfileRepository extends JpaRepository<ExternalCustomerProfileEntity, Long> {
}
