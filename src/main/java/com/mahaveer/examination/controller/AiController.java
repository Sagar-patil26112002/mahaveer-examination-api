package com.mahaveer.examination.controller;

import com.mahaveer.examination.ai.AiWorkflowService;
import com.mahaveer.examination.dto.AiDtos.AiProgressEvent;
import com.mahaveer.examination.dto.AiDtos.AiStatusResponse;
import com.mahaveer.examination.dto.AiDtos.ExplainQuestionRequest;
import com.mahaveer.examination.dto.AiDtos.ExplainQuestionResponse;
import com.mahaveer.examination.dto.AiDtos.GenerateQuestionsRequest;
import com.mahaveer.examination.dto.AiDtos.GeneratedQuestionsResponse;
import com.mahaveer.examination.security.AuthPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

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
        return new AiStatusResponse(aiWorkflowService.isConfigured(), aiWorkflowService.studentExplanationsEnabled());
    }

    @PostMapping("/questions/generate")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public GeneratedQuestionsResponse generateQuestions(
            @Valid @RequestBody GenerateQuestionsRequest request,
            @RequestParam(required = false) Long instituteId,
            @RequestParam(required = false) UUID requestId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return aiWorkflowService.generateAndSaveDraftQuestions(request, principal, instituteId, requestId, event -> {});
    }

    @PostMapping(value = "/questions/generate-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public SseEmitter generateQuestionsStream(
            @Valid @RequestBody GenerateQuestionsRequest request,
            @RequestParam(required = false) Long instituteId,
            @RequestParam(required = false) UUID requestId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        SseEmitter emitter = new SseEmitter(180_000L);
        CompletableFuture.runAsync(() -> {
            try {
                GeneratedQuestionsResponse result = aiWorkflowService.generateAndSaveDraftQuestions(request, principal, instituteId, requestId, event -> {
                    try {
                        emitter.send(SseEmitter.event().name("progress").data(event));
                    } catch (IOException ignored) {
                        // Client disconnected.
                    }
                });
                emitter.send(SseEmitter.event().name("progress").data(new AiProgressEvent(
                        "DONE",
                        "Generated " + result.createdCount() + " draft MCQs for QA review.",
                        result.createdCount(),
                        result.createdCount(),
                        result.codes()
                )));
                emitter.complete();
            } catch (IOException ignored) {
                // The client disconnected after the transaction finished.
            } catch (Exception ex) {
                try {
                    String message = ex.getMessage() != null ? ex.getMessage() : "AI generation failed";
                    emitter.send(SseEmitter.event().name("error")
                            .data(new AiProgressEvent("ERROR", message, 0, 0, List.of())));
                } catch (IOException ignored) {
                    // Client disconnected.
                }
                emitter.complete();
            }
        });
        return emitter;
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
