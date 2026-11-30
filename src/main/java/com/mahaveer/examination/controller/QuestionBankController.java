package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.QuestionEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.QuestionBankService;
import com.mahaveer.examination.dto.PhaseDtos.*;
import jakarta.validation.Valid;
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
    public List<java.util.Map<String, Object>> listQuestions(@RequestParam(required = false) String qaStatus) {
        return service.listQuestionsFull(qaStatus, false);
    }

    @GetMapping("/practice")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    public List<java.util.Map<String, Object>> listPracticeQuestions() {
        return service.listQuestionsFull(null, true);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_TEACHER', 'INSTITUTE_ADMIN')")
    public QuestionEntity createQuestion(
            @Valid @RequestBody CreateQuestionRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.createQuestion(request, principal);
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
