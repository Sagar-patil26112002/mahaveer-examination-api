package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.dto.PhaseDtos.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class QuestionBankService {

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final SubjectRepository subjectRepository;
    private final SubjectCatalogService subjectCatalog;
    private final QuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final QuestionMappingRepository mappingRepository;
    private final AuditLogRepository auditLogRepository;
    private final InstituteOperationsService instituteOperations;

    public List<QuestionEntity> listQuestions(String qaStatus) {
        if (qaStatus != null && !qaStatus.isBlank()) {
            return questionRepository.findByOwnerInstituteIdIsNullAndQaStatusOrderByIdDesc(qaStatus.trim().toUpperCase());
        }
        return questionRepository.findByOwnerInstituteIdIsNullOrderByIdDesc();
    }

    public List<Map<String, Object>> listQuestionsFull(String qaStatus, boolean practiceOnly, boolean includeUnpublished) {
        List<QuestionEntity> list = practiceOnly
                ? questionRepository.findByOwnerInstituteIdIsNullAndQaStatusAndPracticeOnlyTrueOrderByIdDesc("PUBLISHED")
                : includeUnpublished
                    ? listQuestions(qaStatus)
                    : questionRepository.findByOwnerInstituteIdIsNullAndQaStatusOrderByIdDesc("PUBLISHED");
        return describeQuestions(list);
    }

    public List<Map<String, Object>> listMyQuestions(AuthPrincipal principal, Long instituteId) {
        if (instituteId != null) instituteOperations.requireActiveInstituteAccess(instituteId, principal);
        return describeQuestions(questionRepository.findByCreatedByUserIdOrderByIdDesc(principal.userId())
                .stream().filter(question -> question.getOwnerInstituteId() == null
                        || question.getOwnerInstituteId().equals(instituteId)).toList());
    }

    public List<Map<String, Object>> listInstituteQuestions(Long instituteId, AuthPrincipal principal, boolean review) {
        instituteOperations.requireActiveInstituteAccess(instituteId, principal);
        if (review) {
            List<QuestionEntity> reviewQueue = questionRepository.findByOwnerInstituteIdOrderByIdDesc(instituteId).stream()
                    .filter(question -> "REVIEW".equals(question.getQaStatus()) || "APPROVED".equals(question.getQaStatus()))
                    .toList();
            return describeQuestions(reviewQueue);
        }
        List<QuestionEntity> questions = new ArrayList<>(listQuestions("PUBLISHED"));
        questions.addAll(questionRepository.findByOwnerInstituteIdAndQaStatusOrderByIdDesc(instituteId, "PUBLISHED"));
        return describeQuestions(questions);
    }

    private List<Map<String, Object>> describeQuestions(List<QuestionEntity> list) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (QuestionEntity q : list) {
            String subjectName = subjectRepository.findById(q.getSubjectId()).map(SubjectEntity::getName).orElse("General");
            Map<String, String> opts = new LinkedHashMap<>();
            for (QuestionOptionEntity o : optionRepository.findByQuestionIdOrderByOptionKeyAsc(q.getId())) {
                opts.put(o.getOptionKey(), o.getOptionText());
            }
            var mappings = mappingRepository.findByQuestionId(q.getId()).stream()
                    .map(m -> Map.of(
                            "board", m.getBoardName(),
                            "classLevel", m.getClassLevel(),
                            "exam", m.getExamCode()
                    ))
                    .toList();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", q.getId());
            row.put("code", q.getCode());
            row.put("subject", subjectName);
            row.put("subjectId", q.getSubjectId());
            row.put("classLevel", q.getClassLevel());
            row.put("chapter", q.getChapter());
            row.put("topic", q.getTopic());
            row.put("difficulty", q.getDifficulty());
            row.put("isPyq", q.getIsPyq());
            row.put("practiceOnly", q.isPracticeOnly());
            row.put("keepChoiceOrder", q.isKeepChoiceOrder());
            row.put("pyqTag", q.getPyqTag());
            row.put("sourceRef", q.getSourceRef());
            row.put("qaStatus", q.getQaStatus());
            row.put("ownerInstituteId", q.getOwnerInstituteId());
            row.put("stem", q.getStem());
            row.put("options", opts);
            row.put("correctOption", q.getCorrectOption());
            row.put("explanation", q.getExplanation());
            row.put("mappings", mappings);
            out.add(row);
        }
        return out;
    }

    public List<Long> listBookmarks(Long userId) {
        return jdbc.queryForList("""
                select bookmark.question_id from bookmarks bookmark
                join questions question on question.id = bookmark.question_id
                where bookmark.user_id = ? and question.practice_only = true
                  and question.qa_status = 'PUBLISHED' and question.owner_institute_id is null
                order by bookmark.created_at desc, bookmark.id desc
                """, Long.class, userId);
    }

    @Transactional
    public void setBookmark(Long userId, Long questionId, boolean saved) {
        users.findForUpdateById(userId).orElseThrow();
        if (!saved) {
            jdbc.update("delete from bookmarks where user_id = ? and question_id = ?", userId, questionId);
            return;
        }
        questionRepository.findById(questionId)
                .filter(question -> question.getOwnerInstituteId() == null && question.isPracticeOnly()
                        && "PUBLISHED".equals(question.getQaStatus()))
                .orElseThrow(() -> new IllegalArgumentException("Only published practice questions can be saved"));
        Integer count = jdbc.queryForObject("select count(*) from bookmarks where user_id = ? and question_id = ?",
                Integer.class, userId, questionId);
        if (count == 0) {
            jdbc.update("insert into bookmarks (user_id, question_id) values (?, ?)", userId, questionId);
        }
    }

    @Transactional
    public QuestionEntity createQuestion(CreateQuestionRequest req, AuthPrincipal principal) {
        return createQuestion(req, principal, null);
    }

    @Transactional
    public QuestionEntity createQuestion(CreateQuestionRequest req, AuthPrincipal principal, Long instituteId) {
        if (instituteId != null) {
            if (principal == null || (principal.role() != RoleType.INSTITUTE_ADMIN
                    && principal.role() != RoleType.INSTITUTE_TEACHER)) {
                throw new AccessDeniedException("Only institute staff can create private questions");
            }
            instituteOperations.requireActiveInstituteAccess(instituteId, principal);
            if (Boolean.TRUE.equals(req.practiceOnly())) {
                throw new IllegalArgumentException("Institute questions are available for institute tests only");
            }
        } else if (principal != null && principal.role() != RoleType.PLATFORM_ADMIN) {
            throw new IllegalArgumentException("Select an institute for this question");
        }
        String code = req.code().trim().toUpperCase();
        if (questionRepository.existsByCodeIgnoreCase(code)) {
            throw new IllegalStateException("Question code already exists: " + code);
        }

        SubjectEntity subject = subjectCatalog.requireActive(req.subjectId(), req.subjectName(), instituteId);

        QuestionEntity saved = questionRepository.save(QuestionEntity.builder()
                .code(code)
                .subjectId(subject.getId())
                .classLevel(req.classLevel().trim())
                .chapter(req.chapter().trim())
                .topic(req.topic().trim())
                .difficulty(req.difficulty().trim().toUpperCase())
                .isPyq(req.isPyq())
                .practiceOnly(Boolean.TRUE.equals(req.practiceOnly()))
                .keepChoiceOrder(Boolean.TRUE.equals(req.keepChoiceOrder()))
                .pyqTag(req.pyqTag())
                .sourceRef(req.sourceRef())
                .qaStatus("DRAFT")
                .stem(req.stem())
                .correctOption(req.correctOption().trim().toUpperCase())
                .explanation(req.explanation())
                .createdByUserId(principal != null ? principal.userId() : null)
                .ownerInstituteId(instituteId)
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
        QuestionEntity q = questionRepository.findForUpdateById(questionId)
                .filter(question -> question.getOwnerInstituteId() == null)
                .orElseThrow(() -> new IllegalArgumentException("Question not found: " + questionId));
        return changeQaStatus(q, nextStatus, principal);
    }

    @Transactional
    public void submitForReview(Long questionId, AuthPrincipal principal) {
        QuestionEntity question = questionRepository.findForUpdateById(questionId)
                .filter(q -> Objects.equals(q.getCreatedByUserId(), principal.userId()))
                .orElseThrow(() -> new AccessDeniedException("You can only submit your own questions"));
        if (question.getOwnerInstituteId() != null) {
            instituteOperations.requireActiveInstituteAccess(question.getOwnerInstituteId(), principal);
        }
        if ("REVIEW".equals(question.getQaStatus())) return;
        if (!"DRAFT".equals(question.getQaStatus())) {
            throw new IllegalStateException("Only drafts can be submitted for review");
        }
        changeQaStatus(question, "REVIEW", principal);
    }

    @Transactional
    public QuestionEntity updateInstituteQaStatus(Long instituteId, Long questionId, String status, AuthPrincipal principal) {
        instituteOperations.requireActiveInstituteAccess(instituteId, principal);
        QuestionEntity question = questionRepository.findForUpdateById(questionId)
                .filter(q -> Objects.equals(q.getOwnerInstituteId(), instituteId))
                .orElseThrow(() -> new AccessDeniedException("Question does not belong to this institute"));
        String next = status.strip().toUpperCase(java.util.Locale.ROOT);
        if (next.equals(question.getQaStatus())) return question;
        boolean valid = ("REVIEW".equals(question.getQaStatus()) && "APPROVED".equals(next))
                || ("APPROVED".equals(question.getQaStatus()) && "PUBLISHED".equals(next));
        if (!valid) throw new IllegalStateException("Submit the draft for review, approve it, then publish it");
        return changeQaStatus(question, next, principal);
    }

    private QuestionEntity changeQaStatus(QuestionEntity q, String nextStatus, AuthPrincipal principal) {
        q.setQaStatus(nextStatus);
        QuestionEntity saved = questionRepository.save(q);

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal != null ? principal.userId() : null)
                .actorRole(principal != null ? principal.role().name() : "SYSTEM")
                .actionType("MCQ_QA_TRANSITION")
                .scope("Content QA")
                .detail(q.getOwnerInstituteId() == null
                        ? "Question " + q.getCode() + " moved to " + nextStatus
                        : "An institute question moved to " + nextStatus)
                .build());
        return saved;
    }
}
