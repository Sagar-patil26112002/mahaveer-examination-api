package com.mahaveer.examination.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request and response contracts for AI-assisted authoring and student explanations.
 */
public final class AiDtos {

    private AiDtos() {
    }

    public record GenerateQuestionsRequest(
            @NotNull Long subjectId,
            @NotBlank @Size(max = 120) String chapter,
            @NotBlank @Size(max = 120) String topic,
            @NotBlank @Size(max = 30) String difficulty,
            @Size(max = 40) String classLevel,
            @Size(max = 60) String examCode,
            @Size(max = 40) String boardName,
            @Min(1) @Max(10) Integer count,
            Boolean practiceOnly
    ) {
    }

    public record GeneratedMcqDraft(
            String stem,
            String optionA,
            String optionB,
            String optionC,
            String optionD,
            String correctOption,
            String explanation
    ) {
    }

    public record GeneratedMcqBatch(List<GeneratedMcqDraft> questions) {
    }

    public record ExplainQuestionRequest(@Size(max = 10) String selectedOption) {
    }

    public record ExplainQuestionResponse(Long questionId, String explanation) {
    }

    public record AiStatusResponse(boolean configured, boolean studentExplanationsEnabled) {
    }

    public record GeneratedQuestionsResponse(int createdCount, List<Long> questionIds, List<String> codes) {
    }

    public record AiProgressEvent(
            String stage,
            String message,
            int completed,
            int total,
            List<String> codes
    ) {
    }
}
