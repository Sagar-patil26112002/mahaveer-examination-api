package com.mahaveer.examination.repository;

import com.mahaveer.examination.entity.TestAttemptEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TestAttemptRepository extends JpaRepository<TestAttemptEntity, Long> {
    Optional<TestAttemptEntity> findByIdAndUserId(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TestAttemptEntity> findForUpdateById(Long id);
    Optional<TestAttemptEntity> findFirstByUserIdAndTestIdAndStatusAndExpiresAtAfterOrderByIdDesc(
            Long userId, Long testId, String status, Instant now);

    @Query("""
            select a.id from TestAttemptEntity a where a.status = 'IN_PROGRESS' and a.expiresAt <= :now order by a.expiresAt
            """)
    List<Long> findExpiredIds(@Param("now") Instant now,
                              Pageable page);

    List<TestAttemptEntity> findAllByOrderByStartedAtDesc(Pageable page);

    @Query("""
            select attempt from TestAttemptEntity attempt, ExamAssignmentEntity assignment
            where attempt.assignmentId = assignment.id and assignment.instituteId in :institutes
              and (:teacher = false or assignment.batchId in :batches)
            order by attempt.startedAt desc
            """)
    List<TestAttemptEntity> findStaffAttempts(Collection<Long> institutes, boolean teacher,
            Collection<Long> batches, Pageable page);

    long countByUserIdAndTestId(Long userId, Long testId);
    List<TestAttemptEntity> findByUserIdOrderByStartedAtDesc(Long userId);
}
