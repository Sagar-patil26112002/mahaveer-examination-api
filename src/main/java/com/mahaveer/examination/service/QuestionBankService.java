package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.dto.PhaseDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class QuestionBankService {

    private final SubjectRepository subjectRepository;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final QuestionMappingRepository mappingRepository;
    private final AuditLogRepository auditLogRepository;

    public List<QuestionEntity> listQuestions(String qaStatus) {
        if (qaStatus != null && !qaStatus.isBlank()) {
            return questionRepository.findByQaStatusOrderByIdDesc(qaStatus.trim().toUpperCase());
        }
        return questionRepository.findAll();
    }

    public List<java.util.Map<String, Object>> listQuestionsFull(String qaStatus, boolean practiceOnly) {
        List<QuestionEntity> list = practiceOnly
                ? questionRepository.findByQaStatusAndPracticeOnlyTrueOrderByIdDesc("PUBLISHED")
                : listQuestions(qaStatus);
        java.util.List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
        for (QuestionEntity q : list) {
            String subjectName = subjectRepository.findById(q.getSubjectId()).map(SubjectEntity::getName).orElse("General");
            java.util.Map<String, String> opts = new java.util.LinkedHashMap<>();
            for (QuestionOptionEntity o : optionRepository.findByQuestionIdOrderByOptionKeyAsc(q.getId())) {
                opts.put(o.getOptionKey(), o.getOptionText());
            }
            var mappings = mappingRepository.findByQuestionId(q.getId()).stream()
                    .map(m -> java.util.Map.of(
                            "board", m.getBoardName(),
                            "classLevel", m.getClassLevel(),
                            "exam", m.getExamCode()
                    ))
                    .toList();
            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("id", q.getId());
            row.put("code", q.getCode());
            row.put("subject", subjectName);
            row.put("classLevel", q.getClassLevel());
            row.put("chapter", q.getChapter());
            row.put("topic", q.getTopic());
            row.put("difficulty", q.getDifficulty());
            row.put("isPyq", q.getIsPyq());
            row.put("practiceOnly", q.isPracticeOnly());
            row.put("pyqTag", q.getPyqTag());
            row.put("sourceRef", q.getSourceRef());
            row.put("qaStatus", q.getQaStatus());
            row.put("stem", q.getStem());
            row.put("options", opts);
            row.put("correctOption", q.getCorrectOption());
            row.put("explanation", q.getExplanation());
            row.put("mappings", mappings);
            out.add(row);
        }
        return out;
    }

    @Transactional
    public QuestionEntity createQuestion(CreateQuestionRequest req, AuthPrincipal principal) {
        String code = req.code().trim().toUpperCase();
        if (questionRepository.existsByCodeIgnoreCase(code)) {
            throw new IllegalStateException("Question code already exists: " + code);
        }

        SubjectEntity subject = subjectRepository.findByNameIgnoreCase(req.subjectName().trim())
                .orElseGet(() -> subjectRepository.save(SubjectEntity.builder().name(req.subjectName().trim()).build()));

        QuestionEntity saved = questionRepository.save(QuestionEntity.builder()
                .code(code)
                .subjectId(subject.getId())
                .classLevel(req.classLevel().trim())
                .chapter(req.chapter().trim())
                .topic(req.topic().trim())
                .difficulty(req.difficulty().trim().toUpperCase())
                .isPyq(req.isPyq())
                .practiceOnly(Boolean.TRUE.equals(req.practiceOnly()))
                .pyqTag(req.pyqTag())
                .sourceRef(req.sourceRef())
                .qaStatus("DRAFT")
                .stem(req.stem())
                .correctOption(req.correctOption().trim().toUpperCase())
                .explanation(req.explanation())
                .createdByUserId(principal != null ? principal.userId() : null)
                .build());

        req.options().forEach((key, text) -> optionRepository.save(QuestionOptionEntity.builder()
                .questionId(saved.getId())
                .optionKey(key.trim().toUpperCase())
                .optionText(text)
                .build()));

        if (req.mappings() != null) {
            for (QuestionMappingDto m : req.mappings()) {
                mappingRepository.save(QuestionMappingEntity.builder()
                        .questionId(saved.getId())
                        .boardName(m.boardName().trim())
                        .classLevel(m.classLevel().trim())
                        .examCode(m.examCode().trim().toUpperCase())
                        .build());
            }
        }
        return saved;
    }

    @Transactional
    public QuestionEntity updateQaStatus(Long questionId, String qaStatus, AuthPrincipal principal) {
        String nextStatus = qaStatus.trim().toUpperCase();
        if (!List.of("DRAFT", "REVIEW", "APPROVED", "PUBLISHED").contains(nextStatus)) {
            throw new IllegalArgumentException("Invalid QA status: " + nextStatus);
        }
        QuestionEntity q = questionRepository.findById(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found: " + questionId));
        q.setQaStatus(nextStatus);
        QuestionEntity saved = questionRepository.save(q);

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal != null ? principal.userId() : null)
                .actorRole(principal != null ? principal.role().name() : "SYSTEM")
                .actionType("MCQ_QA_TRANSITION")
                .scope("Content QA")
                .detail("Question " + q.getCode() + " moved to " + nextStatus)
                .build());
        return saved;
    }
}
