package com.mahaveer.examination;

import com.mahaveer.examination.ai.AiTextGenerator.TokenUsage;
import com.mahaveer.examination.ai.SpringAiTextGenerator;
import com.mahaveer.examination.dto.AiDtos.GenerateQuestionsRequest;
import com.mahaveer.examination.entity.QuestionEntity;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpringAiUsageTest {
    @Test
    void generatorKeepsStructuredOutputAndRecordsOneProviderTotal() {
        ChatModel model = mock(ChatModel.class);
        when(model.call(any(Prompt.class))).thenReturn(response("""
                {"questions":[{"stem":"What is the answer?","optionA":"One","optionB":"Two",
                  "optionC":"Three","optionD":"Four","correctOption":"A","explanation":"One is correct."}]}
                """, new DefaultUsage(40, 50, 100)));
        var usages = new ArrayList<TokenUsage>();
        var request = new GenerateQuestionsRequest(1L, "Chapter", "Topic", "Easy", null, null, null, 1, false);

        var batch = generator(model).generateMcqs("Subject", request, usages::add);

        assertEquals("What is the answer?", batch.questions().get(0).stem());
        assertEquals(List.of(new TokenUsage("gemini-test", 40, 50, 100)), usages);
        verify(model).call(any(Prompt.class));
    }

    @Test
    void explanationRecordsTheModelResponseEvenWhenContentIsUnusable() {
        ChatModel model = mock(ChatModel.class);
        when(model.call(any(Prompt.class))).thenReturn(response(" ", new DefaultUsage(0, 0, 0)));
        var usages = new ArrayList<TokenUsage>();
        QuestionEntity question = QuestionEntity.builder().stem("What is the answer?").correctOption("A").build();

        assertThrows(IllegalStateException.class,
                () -> generator(model).explainQuestion(question, "Subject", "A", usages::add));

        assertEquals(List.of(new TokenUsage("gemini-test", 0, 0, null)), usages);
        verify(model).call(any(Prompt.class));
    }

    private static SpringAiTextGenerator generator(ChatModel model) {
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        var beans = new StaticListableBeanFactory();
        beans.addBean("chatClientBuilder", ChatClient.builder(model));
        var environment = new MockEnvironment().withProperty("spring.ai.google.genai.api-key", "test");
        return new SpringAiTextGenerator(beans.getBeanProvider(ChatClient.Builder.class), environment);
    }

    private static ChatResponse response(String text, DefaultUsage usage) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().model("gemini-test").usage(usage).build());
    }
}
