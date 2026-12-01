package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.AuditLogEntity;
import com.mahaveer.examination.entity.SubjectEntity;
import com.mahaveer.examination.repository.AuditLogRepository;
import com.mahaveer.examination.repository.ExamDefinitionRepository;
import com.mahaveer.examination.repository.SubjectRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SubjectCatalogService {
    private final SubjectRepository subjects;
    private final ExamDefinitionRepository exams;
    private final AuditLogRepository audit;

    public List<SubjectEntity> list(boolean includeArchived) {
        return includeArchived ? subjects.findAllByOrderByNameAsc() : subjects.findByActiveTrueOrderByNameAsc();
    }

    public SubjectEntity requireActive(Long id, String name) {
        SubjectEntity subject = (id != null ? subjects.findById(id)
                : subjects.findByNameIgnoreCase(name == null ? "" : name.trim()))
                .orElseThrow(() -> new IllegalArgumentException("Choose a subject created in Settings"));
        if (!subject.isActive()) throw new IllegalArgumentException("This subject is archived");
        return subject;
    }

    @Transactional
    public SubjectEntity save(Long id, String name, boolean active, AuthPrincipal principal) {
        String normalized = name.strip().replaceAll("\s+", " ");
        if (normalized.isBlank() || normalized.length() > 120 || normalized.contains(",")) {
            throw new IllegalArgumentException("Use a subject name up to 120 characters without commas");
        }
        if (subjects.findByNameIgnoreCase(normalized).filter(s -> !s.getId().equals(id)).isPresent()) {
            throw new IllegalStateException("A subject with that name already exists");
        }

        SubjectEntity subject = id == null ? new SubjectEntity() : subjects.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Subject not found"));
        if (id != null && !subject.getName().equals(normalized)) {
            renameLegacyReferences(subject.getName(), normalized);
        }
        subject.setName(normalized);
        subject.setActive(active);
        SubjectEntity saved = subjects.saveAndFlush(subject);
        audit.save(AuditLogEntity.builder().actorUserId(principal.userId()).actorRole(principal.role().name())
                .actionType(id == null ? "SUBJECT_CREATED" : "SUBJECT_UPDATED").scope("Settings")
                .detail("Subject " + saved.getId() + ": " + saved.getName() + " (active=" + active + ")").build());
        return saved;
    }

    private void renameLegacyReferences(String previous, String name) {
        for (var exam : exams.findAll()) {
            if (exam.getSubjectsCsv() == null || !exam.getLinkedSubjects().isEmpty()) continue;
            String updated = Arrays.stream(exam.getSubjectsCsv().split(","))
                    .map(value -> value.trim().equalsIgnoreCase(previous) ? name : value)
                    .collect(Collectors.joining(","));
            if (updated.length() > 500) throw new IllegalArgumentException("Name is too long for a legacy exam track");
            exam.setSubjectsCsv(updated);
        }
    }
}
