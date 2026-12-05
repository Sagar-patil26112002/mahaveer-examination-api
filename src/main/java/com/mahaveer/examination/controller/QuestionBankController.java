package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.QuestionEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.entity.RoleType;
import com.mahaveer.examination.service.QuestionBankService;
import com.mahaveer.examination.dto.PhaseDtos.*;
import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/questions")
@RequiredArgsConstructor
public class QuestionBankController {

    private final QuestionBankService service;

    @GetMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public List<Map<String, Object>> listQuestions(
            @RequestParam(required = false) String qaStatus,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        // Drafts include answer keys and explanations. Keep the editorial queue platform-admin-only.
        boolean includeUnpublished = principal != null && principal.role() == RoleType.PLATFORM_ADMIN;
        return service.listQuestionsFull(qaStatus, false, includeUnpublished);
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public List<Map<String, Object>> listMyQuestions(@RequestParam(required = false) Long instituteId,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.listMyQuestions(principal, instituteId);
    }

    @GetMapping("/institute/{instituteId}")
    @PreAuthorize("hasAnyRole('INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public List<Map<String, Object>> listInstituteQuestions(@PathVariable Long instituteId,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.listInstituteQuestions(instituteId, principal, false);
    }

    @GetMapping("/institute/{instituteId}/review")
    @PreAuthorize("hasAnyRole('INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public List<Map<String, Object>> listInstituteReview(@PathVariable Long instituteId,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.listInstituteQuestions(instituteId, principal, true);
    }

    @PatchMapping("/institute/{instituteId}/{id}/status")
    @PreAuthorize("hasAnyRole('INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public QuestionEntity updateInstituteStatus(@PathVariable Long instituteId, @PathVariable Long id,
            @Valid @RequestBody UpdateQaStatusRequest request, @AuthenticationPrincipal AuthPrincipal principal) {
        return service.updateInstituteQaStatus(instituteId, id, request.qaStatus(), principal);
    }

    @PostMapping("/{id}/submit-for-review")
    @PreAuthorize("hasAnyRole('INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void submitForReview(@PathVariable Long id, @AuthenticationPrincipal AuthPrincipal principal) {
        service.submitForReview(id, principal);
    }

    @GetMapping("/practice")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    public List<Map<String, Object>> listPracticeQuestions() {
        return service.listQuestionsFull(null, true, false);
    }

    @GetMapping("/bookmarks")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    public List<Long> listBookmarks(@AuthenticationPrincipal AuthPrincipal principal) {
        return service.listBookmarks(principal.userId());
    }

    @PutMapping("/bookmarks/{questionId}")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveBookmark(@PathVariable Long questionId, @AuthenticationPrincipal AuthPrincipal principal) {
        service.setBookmark(principal.userId(), questionId, true);
    }

    @DeleteMapping("/bookmarks/{questionId}")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBookmark(@PathVariable Long questionId, @AuthenticationPrincipal AuthPrincipal principal) {
        service.setBookmark(principal.userId(), questionId, false);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_TEACHER', 'INSTITUTE_ADMIN')")
    public QuestionEntity createQuestion(
            @Valid @RequestBody CreateQuestionRequest request,
            @RequestParam(required = false) Long instituteId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.createQuestion(request, principal, instituteId);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public QuestionEntity updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateQaStatusRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.updateQaStatus(id, request.qaStatus(), principal);
    }
}
