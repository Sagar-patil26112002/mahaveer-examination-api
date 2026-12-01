package com.mahaveer.examination.service;

import com.mahaveer.examination.repository.TestAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@RequiredArgsConstructor
public class ExpiredExamJob {
    private final TestAttemptRepository attempts;
    private final ExamEngineService exams;

    @Scheduled(fixedDelay = 15000)
    public void finalizeExpired() {
        for (Long id : attempts.findExpiredIds(Instant.now(), PageRequest.of(0, 100))) {
            exams.finalizeExpiredAttempt(id);
        }
    }
}
