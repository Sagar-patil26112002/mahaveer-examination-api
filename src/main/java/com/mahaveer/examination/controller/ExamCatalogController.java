package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.ExamDefinitionEntity;
import com.mahaveer.examination.entity.SubjectEntity;
import com.mahaveer.examination.service.SubjectCatalogService;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashSet;
import com.mahaveer.examination.repository.ExamDefinitionRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.dto.ApiDtos.CreateExamTrackRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/exams")
@RequiredArgsConstructor
public class ExamCatalogController {

    private final ExamDefinitionRepository examDefinitionRepository;
    private final SubjectCatalogService subjects;

    @GetMapping
    public List<ExamDefinitionEntity> listActiveExams() {
        return examDefinitionRepository.findByIsActiveTrueOrderByIdAsc();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    @Transactional
    public ExamDefinitionEntity createExamTrack(
            @Valid @RequestBody CreateExamTrackRequest req,
            @AuthenticationPrincipal AuthPrincipal principal) {
        String code = req.code().trim().toUpperCase();
        if (examDefinitionRepository.existsByCodeIgnoreCase(code)) {
            throw new IllegalStateException("Exam code already exists: " + code);
        }
        var selected = new LinkedHashSet<SubjectEntity>();
        if (req.subjectIds() != null) {
            req.subjectIds().forEach(id -> selected.add(subjects.requireActive(id, null)));
        } else if (req.subjects() != null) {
            req.subjects().forEach(name -> selected.add(subjects.requireActive(null, name)));
        }
        if (selected.isEmpty()) throw new IllegalArgumentException("Select at least one subject from Settings");

        return examDefinitionRepository.save(ExamDefinitionEntity.builder()
                .code(code)
                .name(req.name().trim())
                .category(req.category().trim())
                .description(req.description())
                .defaultCorrectMarks(
                        req.defaultCorrectMarks() != null ? req.defaultCorrectMarks() : new BigDecimal("4.00"))
                .defaultIncorrectMarks(
                        req.defaultIncorrectMarks() != null ? req.defaultIncorrectMarks() : new BigDecimal("-1.00"))
                .defaultDurationMinutes(req.defaultDurationMinutes() != null ? req.defaultDurationMinutes() : 60)
                .linkedSubjects(selected)
                .isActive(true)
                .createdByUserId(principal != null ? principal.userId() : null)
                .build());
    }
}
