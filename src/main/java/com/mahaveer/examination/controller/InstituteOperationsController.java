package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.BatchEntity;
import com.mahaveer.examination.entity.InstituteEnrollmentEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.InstituteOperationsService;
import com.mahaveer.examination.dto.PhaseDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/institutes/{instituteId}")
@RequiredArgsConstructor
public class InstituteOperationsController {

    private final InstituteOperationsService service;

    @GetMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public java.util.Map<String, Object> getWorkspace(
            @PathVariable Long instituteId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.getWorkspace(instituteId, principal);
    }

    @PatchMapping("/profile")
    @PreAuthorize("hasRole('INSTITUTE_ADMIN')")
    public java.util.Map<String, Object> updateProfile(@PathVariable Long instituteId,
            @Valid @RequestBody UpdateInstituteProfileRequest request, @AuthenticationPrincipal AuthPrincipal principal) {
        return service.updateProfile(instituteId, request, principal);
    }

    public record BatchTeacherRequest(Long teacherUserId) {}

    @PatchMapping("/batches/{batchId}/teacher")
    @PreAuthorize("hasRole('INSTITUTE_ADMIN')")
    public BatchEntity updateBatchTeacher(@PathVariable Long instituteId, @PathVariable Long batchId,
            @RequestBody BatchTeacherRequest request, @AuthenticationPrincipal AuthPrincipal principal) {
        return service.updateBatchTeacher(instituteId, batchId, request.teacherUserId(), principal);
    }

    @GetMapping("/faculty")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public List<java.util.Map<String, Object>> listFaculty(
            @PathVariable Long instituteId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listFaculty(instituteId, principal);
    }

    @PostMapping("/faculty")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public java.util.Map<String, Object> registerFaculty(
            @PathVariable Long instituteId,
            @Valid @RequestBody RegisterFacultyRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.registerFaculty(instituteId, request, principal);
    }

    @GetMapping("/students")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public List<java.util.Map<String, Object>> listStudents(
            @PathVariable Long instituteId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listEnrolledStudents(instituteId, principal);
    }

    @GetMapping("/batches")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN', 'INSTITUTE_TEACHER')")
    public List<BatchEntity> listBatches(
            @PathVariable Long instituteId,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listBatches(instituteId, principal);
    }

    @PostMapping("/batches")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public BatchEntity createBatch(
            @PathVariable Long instituteId,
            @Valid @RequestBody CreateBatchRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.createBatch(instituteId, request, principal);
    }

    @PostMapping("/students")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public InstituteEnrollmentEntity enrollStudent(
            @PathVariable Long instituteId,
            @Valid @RequestBody EnrollStudentRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.enrollSingleStudent(instituteId, request, principal);
    }

    @PostMapping("/students/bulk-import")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public BulkImportReport bulkImport(
            @PathVariable Long instituteId,
            @RequestBody List<BulkStudentRow> rows,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.bulkImportStudents(instituteId, rows, principal);
    }

    @PatchMapping("/students/{enrollmentId}/status")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public InstituteEnrollmentEntity updateEnrollmentStatus(
            @PathVariable Long instituteId,
            @PathVariable Long enrollmentId,
            @RequestBody java.util.Map<String, String> body,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.updateEnrollmentStatus(instituteId, enrollmentId, body.get("status"), principal);
    }
}
