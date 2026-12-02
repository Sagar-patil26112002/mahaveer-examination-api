package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.ExamAssignmentEntity;
import com.mahaveer.examination.entity.TestEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.ExamEngineService;
import com.mahaveer.examination.dto.PhaseDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
    public List<Map<String, Object>> listTests(@AuthenticationPrincipal AuthPrincipal principal) {
        return service.listTests(principal);
    }

    @GetMapping("/exams/attempt-review")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public StaffAttemptReport reviewAttempts(@AuthenticationPrincipal AuthPrincipal principal,
                                             @RequestParam(required = false) Long instituteId) {
        return service.reviewAttempts(principal, instituteId);
    }

    @GetMapping("/exams/attempts/me")
    @PreAuthorize("isAuthenticated()")
    public List<Map<String, Object>> myAttempts(
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listMyAttempts(principal.userId());
    }

    @GetMapping("/exams/attempts/{attemptId}/status")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    public AttemptStatusResponse attemptStatus(@PathVariable Long attemptId,
                                               @AuthenticationPrincipal AuthPrincipal principal) {
        return service.attemptStatus(attemptId, principal.userId());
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
            @RequestHeader("X-Exam-Editor") UUID editor,
            @RequestParam(defaultValue = "false") boolean takeover,
            @RequestParam(defaultValue = "false") boolean fullscreen,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.startAttempt(testId, principal, editor.toString(), takeover, fullscreen);
    }

    @PutMapping("/exams/attempts/{attemptId}/draft")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveDraft(@PathVariable Long attemptId, @RequestHeader("X-Exam-Editor") UUID editor,
                          @Valid @RequestBody SubmitAttemptRequest request,
                          @AuthenticationPrincipal AuthPrincipal principal) {
        service.saveDraft(attemptId, request, principal, editor.toString());
    }

    @PostMapping("/exams/attempts/{attemptId}/activity")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    public ResponseEntity<ExamActivityResult> recordActivity(@PathVariable Long attemptId,
                                                              @RequestHeader("X-Exam-Editor") UUID editor,
                                                              @Valid @RequestBody RecordExamActivityRequest request,
                                                              @AuthenticationPrincipal AuthPrincipal principal) {
        var result = service.recordActivity(attemptId, request, principal, editor.toString());
        return request.eventId() == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(result);
    }

    @PostMapping("/exams/attempts/{attemptId}/submit")
    @PreAuthorize("isAuthenticated()")
    public SubmitAttemptResponse submitAttempt(
            @PathVariable Long attemptId,
            @RequestHeader("X-Exam-Editor") UUID editor,
            @Valid @RequestBody SubmitAttemptRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.submitAttempt(attemptId, request, principal, editor.toString());
    }
}
