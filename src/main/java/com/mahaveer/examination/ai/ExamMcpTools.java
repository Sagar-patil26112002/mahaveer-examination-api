package com.mahaveer.examination.ai;

import com.mahaveer.examination.dto.PhaseDtos.CreateQuestionRequest;
import com.mahaveer.examination.dto.PhaseDtos.QuestionMappingDto;
import com.mahaveer.examination.entity.ExamDefinitionEntity;
import com.mahaveer.examination.entity.QuestionEntity;
import com.mahaveer.examination.entity.SubjectEntity;
import com.mahaveer.examination.repository.ExamDefinitionRepository;
import com.mahaveer.examination.service.QuestionBankService;
import com.mahaveer.examination.service.SubjectCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Spring AI MCP server tools exposing safe curriculum and draft-authoring operations.
 * Access to the MCP HTTP endpoints is restricted to PLATFORM_ADMIN in SecurityConfig.
 */
@Service
@RequiredArgsConstructor
public class ExamMcpTools {

    private final SubjectCatalogService subjectCatalogService;
    private final ExamDefinitionRepository examDefinitionRepository;
    private final QuestionBankService questionBankService;

    @McpTool(name = "list_active_subjects", description = "List active academic subjects configured in the platform")
    public List<Map<String, Object>> listActiveSubjects() {
        return subjectCatalogService.list(false).stream()
                .map(s -> Map.<String, Object>of("id", s.getId(), "name", s.getName()))
                .toList();
    }

    @McpTool(name = "list_exam_tracks", description = "List active exam track definitions such as NEET, JEE_MAIN, etc.")
    public List<Map<String, Object>> listExamTracks() {
        return examDefinitionRepository.findByIsActiveTrueOrderByIdAsc().stream()
                .map(e -> Map.<String, Object>of(
                        "code", e.getCode(),
                        "name", e.getName(),
                        "category", e.getCategory(),
                        "defaultDurationMinutes", e.getDefaultDurationMinutes()
                ))
                .toList();
    }

    @McpTool(name = "create_draft_question", description = "Create a new MCQ in DRAFT status for QA review")
    public Map<String, Object> createDraftQuestion(
            @McpToolParam(description = "Active subject ID", required = true) Long subjectId,
            @McpToolParam(description = "Chapter name", required = true) String chapter,
            @McpToolParam(description = "Topic name", required = true) String topic,
            @McpToolParam(description = "Difficulty: Easy, Medium, or Hard", required = true) String difficulty,
            @McpToolParam(description = "Question stem (supports $...$ LaTeX)", required = true) String stem,
            @McpToolParam(description = "Option A text", required = true) String optionA,
            @McpToolParam(description = "Option B text", required = true) String optionB,
            @McpToolParam(description = "Option C text", required = true) String optionC,
            @McpToolParam(description = "Option D text", required = true) String optionD,
            @McpToolParam(description = "Correct option: A, B, C, or D", required = true) String correctOption,
            @McpToolParam(description = "Step-by-step solution explanation", required = true) String explanation,
            @McpToolParam(description = "Optional exam track code (e.g. NEET)", required = false) String examCode
    ) {
        SubjectEntity subject = subjectCatalogService.requireActive(subjectId, null);
        String code = "MCQ-MCP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        List<QuestionMappingDto> mappings = examCode != null && !examCode.isBlank()
                ? List.of(new QuestionMappingDto("CBSE", "Class 12", examCode.trim().toUpperCase()))
                : List.of();
        QuestionEntity saved = questionBankService.createQuestion(new CreateQuestionRequest(
                code,
                null,
                subject.getId(),
                "Class 12",
                chapter,
                topic,
                difficulty,
                false,
                false,
                false,
                null,
                "MCP Tool",
                stem,
                Map.of("A", optionA, "B", optionB, "C", optionC, "D", optionD),
                correctOption,
                explanation,
                mappings
        ), null);
        return Map.of("id", saved.getId(), "code", saved.getCode(), "qaStatus", saved.getQaStatus());
    }
}
