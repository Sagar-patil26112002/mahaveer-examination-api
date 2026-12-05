package com.mahaveer.examination.ai;

import com.mahaveer.examination.dto.AiDtos.GenerateQuestionsRequest;
import com.mahaveer.examination.dto.AiDtos.GeneratedMcqBatch;
import com.mahaveer.examination.entity.QuestionEntity;

/**
 * Provider-agnostic AI generation port (Dependency Inversion).
 * Implementations may use any Spring AI ChatModel provider without changing callers.
 */
public interface AiTextGenerator {

    /**
     * Returns true when a real LLM API key/provider is configured.
     */
    boolean isConfigured();

    /**
     * Generates structured MCQ drafts for the given subject and topic.
     */
    GeneratedMcqBatch generateMcqs(String subjectName, GenerateQuestionsRequest request);

    /**
     * Produces a step-by-step explanation for a released or practice question.
     */
    String explainQuestion(QuestionEntity question, String subjectName, String selectedOption);
}
