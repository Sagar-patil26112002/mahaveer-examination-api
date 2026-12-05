package com.mahaveer.examination.ai;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ImpersonatedCredentials;
import com.google.genai.Client;
import com.mahaveer.examination.dto.AiDtos.GenerateQuestionsRequest;
import com.mahaveer.examination.dto.AiDtos.GeneratedMcqBatch;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

@Component
@RequiredArgsConstructor
@Slf4j
public class GoogleCloudInstituteAiProvider implements InstituteAiProvider {
    public static final String ID = "GOOGLE_VERTEX";
    private static final List<String> CLOUD_SCOPE = List.of("https://www.googleapis.com/auth/cloud-platform");

    private final SpringAiTextGenerator generator;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void validate(Connection connection) {
        if (!connection.projectId().matches("[a-z][a-z0-9-]{4,28}[a-z0-9]")
                || !connection.location().matches("global|[a-z]+-[a-z]+[0-9]+")
                || !connection.model().matches("gemini-[a-zA-Z0-9._-]+")
                || !connection.serviceAccount().endsWith("@" + connection.projectId() + ".iam.gserviceaccount.com")
                || !connection.serviceAccount().matches("[a-z][a-z0-9-]{4,28}[a-z0-9]@[a-z0-9.-]+")) {
            throw new IllegalArgumentException("Enter a Google Cloud project, its service account, location and Gemini model");
        }
    }

    @Override
    public GeneratedMcqBatch generate(Connection connection, String subject, GenerateQuestionsRequest request,
                                      Consumer<AiTextGenerator.TokenUsage> onUsage) {
        try {
            GoogleCredentials source = GoogleCredentials.getApplicationDefault().createScoped(CLOUD_SCOPE);
            GoogleCredentials credentials = ImpersonatedCredentials.create(
                    source, connection.serviceAccount(), List.of(), CLOUD_SCOPE, 900)
                    .createWithQuotaProject(connection.projectId());
            try (Client client = Client.builder().vertexAI(true).project(connection.projectId())
                    .location(connection.location()).credentials(credentials).build()) {
                var chatModel = GoogleGenAiChatModel.builder()
                        .genAiClient(client)
                        .options(GoogleGenAiChatOptions.builder().model(connection.model()).maxOutputTokens(8192).build())
                        .build();
                return generator.generateMcqs(ChatClient.create(chatModel), subject, request, onUsage);
            }
        } catch (IOException | RuntimeException ex) {
            log.warn("Institute AI request failed through {} for project {} ({})",
                    id(), connection.projectId(), ex.getClass().getSimpleName());
            throw new IllegalStateException("The institute AI request could not complete. Check the project connection and quotas.");
        }
    }
}
