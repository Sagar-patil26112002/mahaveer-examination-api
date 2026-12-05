package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.AuditLogEntity;
import com.mahaveer.examination.entity.RoleType;
import com.mahaveer.examination.entity.SubjectEntity;
import com.mahaveer.examination.repository.AuditLogRepository;
import com.mahaveer.examination.repository.ExamDefinitionRepository;
import com.mahaveer.examination.repository.SubjectRepository;
import com.mahaveer.examination.security.AuthPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SubjectCatalogService {
    private final SubjectRepository subjects;
    private final ExamDefinitionRepository exams;
    private final AuditLogRepository audit;
    private final InstituteOperationsService institutes;

    public List<SubjectEntity> list(boolean includeArchived) {
        return includeArchived ? subjects.findByOwnerInstituteIdIsNullOrderByNameAsc()
                : subjects.findByOwnerInstituteIdIsNullAndActiveTrueOrderByNameAsc();
    }

    public List<SubjectEntity> listInstituteSubjects(Long instituteId, boolean includeArchived, AuthPrincipal principal) {
        requireInstituteCatalogAccess(instituteId, principal, includeArchived);
        return includeArchived ? subjects.findByOwnerInstituteIdOrderByInstituteDisplayNameAsc(instituteId)
                : subjects.findByOwnerInstituteIdAndActiveTrueOrderByInstituteDisplayNameAsc(instituteId);
    }

    public SubjectEntity requireActive(Long id, String name) {
        return requireActive(id, name, null);
    }

    public SubjectEntity requireActive(Long id, String name, Long instituteId) {
        SubjectEntity subject = (id != null ? subjects.findById(id) : findByName(name, instituteId))
                .filter(item -> Objects.equals(item.getOwnerInstituteId(), instituteId))
                .orElseThrow(() -> new IllegalArgumentException("Choose a subject from your question bank’s catalog"));
        if (!subject.isActive()) throw new IllegalArgumentException("This subject is archived");
        return subject;
    }

    @Transactional
    public SubjectEntity save(Long id, String name, boolean active, AuthPrincipal principal) {
        return saveSubject(id, name, active, null, principal);
    }

    @Transactional
    public SubjectEntity saveInstituteSubject(Long instituteId, Long id, String name, boolean active, AuthPrincipal principal) {
        requireInstituteCatalogAccess(instituteId, principal, true);
        return saveSubject(id, name, active, instituteId, principal);
    }

    private SubjectEntity saveSubject(Long id, String name, boolean active, Long instituteId, AuthPrincipal principal) {
        String normalized = cleanName(name);
        if (normalized.isBlank() || normalized.length() > 120 || normalized.contains(",")) {
            throw new IllegalArgumentException("Use a subject name up to 120 characters without commas");
        }
        var subject = id == null ? new SubjectEntity() : subjects.findById(id)
                .filter(item -> Objects.equals(item.getOwnerInstituteId(), instituteId))
                .orElseThrow(() -> new IllegalArgumentException("Subject not found in this catalog"));
        if (findByName(normalized, instituteId).filter(s -> !s.getId().equals(id)).isPresent()) {
            throw new IllegalStateException("A subject with that name already exists");
        }

        if (instituteId == null) {
            if (normalized.toLowerCase(Locale.ROOT).startsWith("institute-subject:")) {
                throw new IllegalArgumentException("Choose a different subject name");
            }
            if (id != null && !subject.getName().equals(normalized)) renameLegacyReferences(subject.getName(), normalized);
            subject.setName(normalized);
        } else {
            if (id == null) {
                subject.setOwnerInstituteId(instituteId);
                // Keep the legacy unique storage column and every existing subject ID.
                subject.setName("institute-subject:" + UUID.randomUUID());
            }
            subject.setInstituteDisplayName(normalized);
            subject.setInstituteNormalizedName(normalized.toLowerCase(Locale.ROOT));
        }
        subject.setActive(active);
        SubjectEntity saved = subjects.saveAndFlush(subject);
        audit.save(AuditLogEntity.builder().actorUserId(principal.userId()).actorRole(principal.role().name())
                .actionType(id == null ? "SUBJECT_CREATED" : "SUBJECT_UPDATED").scope("Settings")
                .detail(instituteId == null
                        ? "Subject " + saved.getId() + ": " + saved.getName() + " (active=" + active + ")"
                        : "Institute subject catalog changed").build());
        return saved;
    }

    private Optional<SubjectEntity> findByName(String name, Long instituteId) {
        String normalized = cleanName(name);
        return instituteId == null ? subjects.findByOwnerInstituteIdIsNullAndNameIgnoreCase(normalized)
                : subjects.findByOwnerInstituteIdAndInstituteNormalizedName(instituteId, normalized.toLowerCase(Locale.ROOT));
    }

    private static String cleanName(String name) {
        return name == null ? "" : name.strip().replaceAll("\\s+", " ");
    }

    private void requireInstituteCatalogAccess(Long instituteId, AuthPrincipal principal, boolean manage) {
        if (principal.role() != RoleType.INSTITUTE_ADMIN
                && (manage || principal.role() != RoleType.INSTITUTE_TEACHER)) {
            throw new AccessDeniedException("You do not have access to this institute subject catalog");
        }
        institutes.requireActiveInstituteAccess(instituteId, principal);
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
