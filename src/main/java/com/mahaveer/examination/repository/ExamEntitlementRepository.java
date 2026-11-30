package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.ExamEntitlementEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.time.Instant;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExamEntitlementRepository extends JpaRepository<ExamEntitlementEntity, Long> {
    @Query("""
            select ent from ExamEntitlementEntity ent
            where ent.userId = :userId and ent.status = 'ACTIVE'
              and (ent.validUntil is null or ent.validUntil > :now)
            order by ent.id desc
            """)
    List<ExamEntitlementEntity> findCurrentByUserId(@Param("userId") Long userId, @Param("now") Instant now);
}
