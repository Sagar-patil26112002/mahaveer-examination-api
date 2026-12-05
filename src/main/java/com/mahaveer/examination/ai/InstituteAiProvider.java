package com.mahaveer.examination.ai;

import com.mahaveer.examination.dto.AiDtos.GenerateQuestionsRequest;
import com.mahaveer.examination.dto.AiDtos.GeneratedMcqBatch;

import java.util.function.Consumer;

public interface InstituteAiProvider {
    record Connection(String provider, String projectId, String location, String serviceAccount, String model,
                      boolean enabled) {}

    String id();

    void validate(Connection connection);

    GeneratedMcqBatch generate(Connection connection, String subject, GenerateQuestionsRequest request,
                               Consumer<AiTextGenerator.TokenUsage> onUsage);
}
