package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.ExamAssignmentEntity;
import com.mahaveer.examination.entity.TestEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.ExamEngineService;
import com.mahaveer.examination.dto.PhaseDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ExamEngineController {

    private final ExamEngineService service;

    @GetMapping("/tests")
    @PreAuthorize("isAuthenticated()")
    public java.util.List<java.util.Map<String, Object>> listTests(@AuthenticationPrincipal AuthPrincipal principal) {
        return service.listTests(principal);
    }

    @GetMapping("/exams/attempts/me")
    @PreAuthorize("isAuthenticated()")
    public java.util.List<java.util.Map<String, Object>> myAttempts(
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listMyAttempts(principal.userId());
    }

    @PostMapping("/tests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public TestEntity createTest(
            @Valid @RequestBody CreateTestRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.createTest(request, principal);
    }

    @PostMapping("/institutes/{instituteId}/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public ExamAssignmentEntity assignTest(
            @PathVariable Long instituteId,
            @Valid @RequestBody AssignTestRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.assignTestToBatch(instituteId, request, principal);
    }

    @PostMapping("/exams/tests/{testId}/start")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    public StartAttemptResponse startAttempt(
            @PathVariable Long testId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.startAttempt(testId, principal);
    }

    @PostMapping("/exams/attempts/{attemptId}/submit")
    @PreAuthorize("isAuthenticated()")
    public SubmitAttemptResponse submitAttempt(
            @PathVariable Long attemptId,
            @Valid @RequestBody SubmitAttemptRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.submitAttempt(attemptId, request, principal);
    }
}
