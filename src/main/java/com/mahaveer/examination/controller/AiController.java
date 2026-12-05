package com.mahaveer.examination.controller;

import com.mahaveer.examination.ai.AiWorkflowService;
import com.mahaveer.examination.dto.AiDtos.AiStatusResponse;
import com.mahaveer.examination.dto.AiDtos.ExplainQuestionRequest;
import com.mahaveer.examination.dto.AiDtos.ExplainQuestionResponse;
import com.mahaveer.examination.dto.AiDtos.GenerateQuestionsRequest;
import com.mahaveer.examination.dto.AiDtos.GeneratedQuestionsResponse;
import com.mahaveer.examination.security.AuthPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for AI-assisted question drafting and student explanations.
 */
@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiWorkflowService aiWorkflowService;

    @GetMapping("/status")
    @PreAuthorize("isAuthenticated()")
    public AiStatusResponse status() {
        return new AiStatusResponse(aiWorkflowService.isConfigured());
    }

    @PostMapping("/questions/generate")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public GeneratedQuestionsResponse generateQuestions(
            @Valid @RequestBody GenerateQuestionsRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return aiWorkflowService.generateAndSaveDraftQuestions(request, principal);
    }

    @PostMapping("/questions/{questionId}/explain")
    @PreAuthorize("hasAnyRole('EXTERNAL_STUDENT', 'INSTITUTE_STUDENT')")
    public ExplainQuestionResponse explainQuestion(
            @PathVariable Long questionId,
            @Valid @RequestBody(required = false) ExplainQuestionRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        String selected = request != null ? request.selectedOption() : null;
        return aiWorkflowService.explainQuestionForStudent(questionId, selected, principal);
    }
}
