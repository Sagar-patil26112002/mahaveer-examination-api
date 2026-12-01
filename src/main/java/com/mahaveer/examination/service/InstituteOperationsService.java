package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.dto.PhaseDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class InstituteOperationsService {

    private final InstituteRepository instituteRepository;
    private final InstituteBranchRepository instituteBranchRepository;
    private final BatchRepository batchRepository;
    private final UserRepository userRepository;
    private final InstituteEnrollmentRepository enrollmentRepository;
    private final InstituteFacultyRepository facultyRepository;
    private final BatchStudentRepository batchStudentRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;

    public Map<String, Object> getWorkspace(Long instituteId, AuthPrincipal principal) {
        InstituteEntity institute = verifyInstituteAccessAndActive(instituteId, principal, false);
        List<String> branches = instituteBranchRepository.findByInstituteId(instituteId).stream()
                .filter(branch -> Boolean.TRUE.equals(branch.getIsActive()))
                .map(InstituteBranchEntity::getName)
                .toList();
        return Map.of("institute", institute, "branches", branches);
    }

    @Transactional
    public Map<String, Object> updateProfile(Long instituteId, UpdateInstituteProfileRequest request, AuthPrincipal principal) {
        InstituteEntity institute = verifyInstituteAccessAndActive(instituteId, principal, true);
        institute.setName(request.name().strip());
        institute.setCity(request.city().strip());
        auditLogRepository.save(AuditLogEntity.builder().actorUserId(principal.userId())
                .actorRole(principal.role().name()).actionType("INSTITUTE_PROFILE_UPDATED")
                .scope("Settings").detail("Institute " + instituteId).build());
        return getWorkspace(instituteId, principal);
    }

    @Transactional
    public BatchEntity updateBatchTeacher(Long instituteId, Long batchId, Long teacherUserId, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, true);
        BatchEntity batch = batchRepository.findById(batchId)
                .filter(b -> instituteId.equals(b.getInstituteId()) && !Boolean.TRUE.equals(b.getIsArchived()))
                .orElseThrow(() -> new AccessDeniedException("Batch is outside this institute"));
        if (teacherUserId != null && !facultyRepository.existsByInstituteIdAndUserIdAndStatus(instituteId, teacherUserId, "ACTIVE")) {
            throw new IllegalArgumentException("Choose an active teacher from this institute");
        }
        batch.setTeacherUserId(teacherUserId);
        auditLogRepository.save(AuditLogEntity.builder().actorUserId(principal.userId())
                .actorRole(principal.role().name()).actionType("BATCH_TEACHER_UPDATED")
                .scope("Settings").detail("Batch " + batchId + " teacher " + teacherUserId).build());
        return batch;
    }

    public void requireActiveInstituteAccess(Long instituteId, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, true);
    }

    private InstituteEntity verifyInstituteAccessAndActive(Long instituteId, AuthPrincipal principal, boolean requireActive) {
        InstituteEntity inst = instituteRepository.findById(instituteId)
                .orElseThrow(() -> new IllegalArgumentException("Institute not found: " + instituteId));

        boolean isAdminOwner = principal.userId().equals(inst.getPrimaryAdminUserId());
        boolean isAssignedTeacher = principal.role() == RoleType.INSTITUTE_TEACHER
                && facultyRepository.existsByInstituteIdAndUserIdAndStatus(instituteId, principal.userId(), "ACTIVE");

        if (principal.role() != RoleType.PLATFORM_ADMIN && !isAdminOwner && !isAssignedTeacher) {
            auditLogRepository.save(AuditLogEntity.builder()
                    .actorUserId(principal.userId())
                    .actorRole(principal.role().name())
                    .actionType("CROSS_TENANT_ACCESS_DENIED")
                    .scope("Security")
                    .detail("Blocked access to institute " + instituteId + " by user " + principal.userId())
                    .build());
            throw new AccessDeniedException("Cross-institute access denied (SEC-01)");
        }

        if (requireActive && !"ACTIVE".equals(inst.getStatus())) {
            throw new IllegalStateException("Institute is not ACTIVE (current status: " + inst.getStatus() + ") (REG-01)");
        }
        return inst;
    }

    public List<java.util.Map<String, Object>> listFaculty(Long instituteId, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, false);
        List<java.util.Map<String, Object>> out = new ArrayList<>();
        for (InstituteFacultyEntity f : facultyRepository.findByInstituteIdAndStatus(instituteId, "ACTIVE")) {
            UserEntity u = userRepository.findById(f.getUserId()).orElse(null);
            if (u == null) continue;
            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("id", f.getId());
            row.put("userId", u.getId());
            row.put("fullName", u.getFullName());
            row.put("email", u.getEmail());
            row.put("phone", u.getPhone() != null ? u.getPhone() : "");
            row.put("subjectSpecialty", f.getSubjectSpecialty() != null ? f.getSubjectSpecialty() : "General");
            row.put("status", f.getStatus());
            out.add(row);
        }
        return out;
    }

    @Transactional
    public java.util.Map<String, Object> registerFaculty(Long instituteId, RegisterFacultyRequest req, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, true);
        String email = req.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalStateException("An account with this email already exists");
        }
        String phone = req.phone() != null && !req.phone().isBlank() ? req.phone().trim() : null;
        if (phone != null && userRepository.existsByPhone(phone)) {
            throw new IllegalStateException("An account with this phone already exists");
        }

        UserEntity user = userRepository.save(UserEntity.builder()
                .email(email)
                .phone(phone)
                .passwordHash(passwordEncoder.encode(req.password()))
                .fullName(req.fullName().trim())
                .primaryRole(RoleType.INSTITUTE_TEACHER)
                .status("ACTIVE")
                .build());

        InstituteFacultyEntity saved = facultyRepository.save(InstituteFacultyEntity.builder()
                .instituteId(instituteId)
                .userId(user.getId())
                .subjectSpecialty(req.subjectSpecialty() != null && !req.subjectSpecialty().isBlank()
                        ? req.subjectSpecialty().trim() : "General")
                .status("ACTIVE")
                .build());

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal.userId())
                .actorRole(principal.role().name())
                .actionType("FACULTY_REGISTERED")
                .scope("Institute")
                .detail("Registered institute faculty " + user.getEmail() + " for institute " + instituteId)
                .build());

        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("id", saved.getId());
        row.put("userId", user.getId());
        row.put("fullName", user.getFullName());
        row.put("email", user.getEmail());
        row.put("phone", user.getPhone() != null ? user.getPhone() : "");
        row.put("subjectSpecialty", saved.getSubjectSpecialty());
        row.put("status", saved.getStatus());
        return row;
    }

    public List<java.util.Map<String, Object>> listEnrolledStudents(Long instituteId, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, false);
        var assignedBatches = principal.role() == RoleType.INSTITUTE_TEACHER
                ? listBatches(instituteId, principal).stream().map(BatchEntity::getId)
                        .collect(java.util.stream.Collectors.toSet())
                : java.util.Set.<Long>of();
        List<java.util.Map<String, Object>> out = new ArrayList<>();
        for (InstituteEnrollmentEntity e : enrollmentRepository.findByInstituteIdAndStatus(instituteId, "ACTIVE")) {
            if (principal.role() == RoleType.INSTITUTE_TEACHER
                    && batchStudentRepository.findByEnrollmentIdAndStatus(e.getId(), "ACTIVE").stream()
                            .noneMatch(membership -> assignedBatches.contains(membership.getBatchId()))) continue;
            UserEntity u = userRepository.findById(e.getUserId()).orElse(null);
            if (u == null) continue;
            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("id", e.getId());
            row.put("userId", u.getId());
            row.put("name", u.getFullName());
            row.put("email", u.getEmail());
            row.put("phone", u.getPhone() != null ? u.getPhone() : "");
            row.put("academicYear", e.getAcademicYear());
            row.put("status", e.getStatus());
            out.add(row);
        }
        return out;
    }

    public List<BatchEntity> listBatches(Long instituteId, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, false);
        return batchRepository.findByInstituteIdAndIsArchivedFalse(instituteId).stream()
                .filter(batch -> principal.role() != RoleType.INSTITUTE_TEACHER
                        || principal.userId().equals(batch.getTeacherUserId())).toList();
    }

    @Transactional
    public BatchEntity createBatch(Long instituteId, CreateBatchRequest req, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, true);
        return batchRepository.save(BatchEntity.builder()
                .instituteId(instituteId)
                .branchId(req.branchId())
                .name(req.name().trim())
                .targetExamCode(req.targetExamCode().trim().toUpperCase())
                .academicYear(req.academicYear().trim())
                .seatCap(req.seatCap() != null ? req.seatCap() : 100)
                .build());
    }

    @Transactional
    public InstituteEnrollmentEntity enrollSingleStudent(Long instituteId, EnrollStudentRequest req, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, true);
        return enrollOrLinkStudent(instituteId, req.fullName(), req.email(), req.phone(), req.academicYear(), req.batchId(), req.password(), new boolean[1]);
    }

    /**
     * REG-03: Bulk-imports valid rows, links existing verified accounts without creating duplicates,
     * and reports duplicates/invalid rows cleanly.
     */
    @Transactional
    public BulkImportReport bulkImportStudents(Long instituteId, List<BulkStudentRow> rows, AuthPrincipal principal) {
        verifyInstituteAccessAndActive(instituteId, principal, true);
        int imported = 0;
        int linked = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();

        for (int i = 0; i < rows.size(); i++) {
            BulkStudentRow row = rows.get(i);
            int rowNum = i + 1;
            if (row.email() == null || row.email().isBlank() || row.fullName() == null || row.fullName().isBlank()
                    || row.academicYear() == null || row.academicYear().isBlank()) {
                skipped++;
                errors.add("Row " + rowNum + " invalid: missing fullName, email, or academicYear.");
                continue;
            }
            try {
                boolean[] wasLinked = new boolean[1];
                enrollOrLinkStudent(instituteId, row.fullName(), row.email(), row.phone(), row.academicYear(), row.batchId(), row.password(), wasLinked);
                imported++;
                if (wasLinked[0]) linked++;
            } catch (IllegalArgumentException | IllegalStateException invalidRow) {
                skipped++;
                errors.add("Row " + rowNum + " skipped: " + invalidRow.getMessage());
            }
        }

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal.userId())
                .actorRole(principal.role().name())
                .actionType("CSV_BULK_IMPORT_COMPLETED")
                .scope("Institute")
                .detail("Imported " + imported + " (" + linked + " linked), skipped " + skipped + " for institute " + instituteId)
                .build());

        return new BulkImportReport(imported, linked, skipped, errors);
    }

    private InstituteEnrollmentEntity enrollOrLinkStudent(
            Long instituteId,
            String fullName,
            String email,
            String phone,
            String academicYear,
            Long batchId,
            String rawPassword,
            boolean[] linkedOut
    ) {
        if (batchId != null && !batchRepository.existsByIdAndInstituteId(batchId, instituteId)) {
            throw new IllegalArgumentException("Batch does not belong to this institute");
        }
        String normEmail = email.trim().toLowerCase();
        Optional<UserEntity> existing = userRepository.findByEmailIgnoreCase(normEmail);
        UserEntity user;
        if (existing.isPresent()) {
            user = existing.get();
            linkedOut[0] = true;
        } else {
            if (rawPassword == null || rawPassword.isBlank()) {
                throw new IllegalArgumentException("A password is required when creating a new student account");
            }
            user = userRepository.save(UserEntity.builder()
                    .email(normEmail)
                    .phone(phone != null && !phone.isBlank() ? phone.trim() : null)
                    .passwordHash(passwordEncoder.encode(rawPassword))
                    .fullName(fullName.trim())
                    .primaryRole(RoleType.INSTITUTE_STUDENT)
                    .status("ACTIVE")
                    .build());
        }

        if (enrollmentRepository.findByInstituteIdAndUserIdAndAcademicYear(instituteId, user.getId(), academicYear.trim()).isPresent()) {
            throw new IllegalStateException(normEmail + " is already enrolled for " + academicYear);
        }

        InstituteEnrollmentEntity enrollment = enrollmentRepository.save(InstituteEnrollmentEntity.builder()
                .instituteId(instituteId)
                .userId(user.getId())
                .academicYear(academicYear.trim())
                .status("ACTIVE")
                .build());

        if (batchId != null && !batchStudentRepository.existsByBatchIdAndEnrollmentId(batchId, enrollment.getId())) {
            batchStudentRepository.save(BatchStudentEntity.builder()
                    .batchId(batchId)
                    .enrollmentId(enrollment.getId())
                    .status("ACTIVE")
                    .build());
        }
        return enrollment;
    }

    @Transactional
    public InstituteEnrollmentEntity updateEnrollmentStatus(
            Long instituteId,
            Long enrollmentId,
            String status,
            AuthPrincipal principal
    ) {
        verifyInstituteAccessAndActive(instituteId, principal, false);
        InstituteEnrollmentEntity enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new IllegalArgumentException("Enrollment not found: " + enrollmentId));
        if (!enrollment.getInstituteId().equals(instituteId)) {
            throw new AccessDeniedException("Enrollment does not belong to institute " + instituteId);
        }
        String norm = status != null ? status.trim().toUpperCase() : "ACTIVE";
        enrollment.setStatus("TRANSFERRED".equals(norm) ? "TRANSFERRED" : "ACTIVE");
        InstituteEnrollmentEntity saved = enrollmentRepository.save(enrollment);

        auditLogRepository.save(AuditLogEntity.builder()
                .actorUserId(principal.userId())
                .actorRole(principal.role().name())
                .actionType("ENROLLMENT_STATUS_UPDATED")
                .scope("Institute")
                .detail("Enrollment " + enrollmentId + " status set to " + saved.getStatus())
                .build());
        return saved;
    }
}
