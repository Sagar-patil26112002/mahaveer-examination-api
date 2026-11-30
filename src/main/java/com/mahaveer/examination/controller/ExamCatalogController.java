package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.ExamDefinitionEntity;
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

    @GetMapping
    public List<ExamDefinitionEntity> listActiveExams() {
        return examDefinitionRepository.findByIsActiveTrueOrderByIdAsc();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public ExamDefinitionEntity createExamTrack(
            @Valid @RequestBody CreateExamTrackRequest req,
            @AuthenticationPrincipal AuthPrincipal principal) {
        String code = req.code().trim().toUpperCase();
        if (examDefinitionRepository.existsByCodeIgnoreCase(code)) {
            throw new IllegalStateException("Exam code already exists: " + code);
        }
        String subjectsCsv = req.subjects() != null && !req.subjects().isEmpty()
                ? String.join(",", req.subjects())
                : "General Studies";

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
                .subjectsCsv(subjectsCsv)
                .isActive(true)
                .createdByUserId(principal != null ? principal.userId() : null)
                .build());
    }
}
