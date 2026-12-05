package com.mahaveer.examination.ai;

import com.mahaveer.examination.dto.AiDtos.GenerateQuestionsRequest;
import com.mahaveer.examination.dto.AiDtos.GeneratedMcqBatch;
import com.mahaveer.examination.entity.QuestionEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;

/**
 * Spring AI {@link ChatClient} implementation of {@link AiTextGenerator}.
 * Swapping providers (Gemini, OpenAI, Anthropic, Ollama) only requires changing the starter and config.
 */
@Component
@RequiredArgsConstructor
public class SpringAiTextGenerator implements AiTextGenerator {

    private static final String UNCONFIGURED_PLACEHOLDER = "not-configured";

    private final ObjectProvider<ChatClient.Builder> chatClientBuilderProvider;
    private final Environment environment;

    @Override
    public boolean isConfigured() {
        if (chatClientBuilderProvider.getIfAvailable() == null) {
            return false;
        }
        return hasConfiguredKey("spring.ai.google.genai.api-key")
                || hasConfiguredKey("spring.ai.openai.api-key")
                || hasConfiguredKey("spring.ai.anthropic.api-key");
    }

    @Override
    public GeneratedMcqBatch generateMcqs(String subjectName, GenerateQuestionsRequest request, Consumer<TokenUsage> onUsage) {
        return generateMcqs(requireClient(), subjectName, request, onUsage);
    }

    GeneratedMcqBatch generateMcqs(ChatClient client, String subjectName, GenerateQuestionsRequest request,
                                   Consumer<TokenUsage> onUsage) {
        int count = request.count() != null ? request.count() : 3;
        String classLevel = request.classLevel() != null && !request.classLevel().isBlank()
                ? request.classLevel().trim()
                : "Class 12";
        String examHint = request.examCode() != null && !request.examCode().isBlank()
                ? request.examCode().trim().toUpperCase()
                : "competitive entrance";

        String systemPrompt = """
                You are an expert academic question author for Indian competitive exams (NEET, JEE, MHT-CET, CUET, GATE).
                Generate accurate single-choice MCQs with 4 options (A, B, C, D) and a clear step-by-step explanation.
                Use $...$ for inline LaTeX math and $$...$$ for display equations where helpful.
                correctOption must be strictly one of: A, B, C, or D.
                """;

        String userPrompt = String.format(
                "Create %d %s-level MCQs for Subject: %s, Class: %s, Chapter: %s, Topic: %s, Target Exam: %s.",
                count,
                request.difficulty().trim(),
                subjectName,
                classLevel,
                request.chapter().trim(),
                request.topic().trim(),
                examHint
        );

        GeneratedMcqBatch batch = client.prompt()
                .advisors(new UsageAdvisor(onUsage))
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .entity(GeneratedMcqBatch.class);

        if (batch == null || batch.questions() == null || batch.questions().isEmpty()) {
            throw new IllegalStateException("AI provider returned no questions. Please try again.");
        }
        return batch;
    }

    @Override
    public String explainQuestion(QuestionEntity question, String subjectName, String selectedOption,
                                  Consumer<TokenUsage> onUsage) {
        ChatClient client = requireClient();
        String systemPrompt = """
                You are a concise, encouraging STEM tutor.
                Explain why the correct answer is right, and if the student picked a wrong option, explain the misconception gently.
                Use $...$ for inline LaTeX math when needed.
                """;

        String studentChoice = selectedOption != null && !selectedOption.isBlank()
                ? "Student selected: Option " + selectedOption.trim().toUpperCase()
                : "Student did not specify a selected option.";

        String userPrompt = String.format(
                "Subject: %s | Chapter: %s | Topic: %s%nQuestion: %s%nCorrect Option: %s%nExisting Solution Note: %s%n%s",
                subjectName,
                question.getChapter(),
                question.getTopic(),
                question.getStem(),
                question.getCorrectOption(),
                question.getExplanation(),
                studentChoice
        );

        String response = client.prompt()
                .advisors(new UsageAdvisor(onUsage))
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();

        if (response == null || response.isBlank()) {
            throw new IllegalStateException("AI provider returned an empty explanation.");
        }
        return response.trim();
    }

    private record UsageAdvisor(Consumer<TokenUsage> onUsage) implements CallAdvisor {
        @Override
        public String getName() {
            return "Mahaveer AI usage";
        }

        @Override
        public int getOrder() {
            return 0;
        }

        @Override
        public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
            ChatClientResponse result = chain.nextCall(request);
            ChatResponse response = result.chatResponse();
            ChatResponseMetadata metadata = response == null ? null : response.getMetadata();
            Usage usage = metadata == null ? null : metadata.getUsage();
            Integer total = usage == null ? null : usage.getTotalTokens();
            // Spring AI's Gemini adapter can supply a zero-filled Usage for missing provider metadata.
            onUsage.accept(new TokenUsage(
                    metadata == null ? null : metadata.getModel(),
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens(),
                    total != null && total > 0 ? total : null
            ));
            return result;
        }
    }

    private ChatClient requireClient() {
        if (!isConfigured()) {
            throw new IllegalStateException("AI provider key is not configured on the server (set GEMINI_API_KEY).");
        }
        ChatClient.Builder builder = chatClientBuilderProvider.getIfAvailable();
        if (builder == null) {
            throw new IllegalStateException("No Spring AI ChatClient is available.");
        }
        return builder.build();
    }

    private boolean hasConfiguredKey(String propertyKey) {
        String value = environment.getProperty(propertyKey);
        return value != null && !value.isBlank() && !UNCONFIGURED_PLACEHOLDER.equals(value.trim());
    }
}
