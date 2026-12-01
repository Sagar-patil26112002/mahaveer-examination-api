package com.mahaveer.examination.service;

import com.mahaveer.examination.entity.*;
import com.mahaveer.examination.repository.*;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.security.JwtService;
import com.mahaveer.examination.dto.ApiDtos.*;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class AuthService {

        private final UserRepository userRepository;
        private final StudentProfileRepository studentProfileRepository;
        private final ExternalCustomerProfileRepository externalProfileRepository;
        private final InstituteRepository instituteRepository;
        private final InstituteEnrollmentRepository enrollmentRepository;
        private final InstituteFacultyRepository facultyRepository;
        private final InstituteBranchRepository branchRepository;
        private final AuditLogRepository auditLogRepository;
        private final PasswordEncoder passwordEncoder;
        private final JwtService jwtService;

        public AuthResponse login(LoginRequest req) {
                UserEntity user = userRepository.findByEmailIgnoreCase(req.email().trim())
                                .orElseThrow(() -> new IllegalArgumentException("Invalid email or password"));
                if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
                        throw new IllegalArgumentException("Invalid email or password");
                }
                String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getPrimaryRole());
                String context = user.getPrimaryRole() == RoleType.EXTERNAL_STUDENT
                                ? "INDEPENDENT_EXTERNAL"
                                : user.getPrimaryRole().name();
                return new AuthResponse(token, user.getId(), user.getFullName(), user.getEmail(), user.getPrimaryRole(),
                                context, resolveInstituteId(user));
        }

        public AuthResponse getCurrentUser(AuthPrincipal principal) {
                UserEntity user = userRepository.findById(principal.userId())
                                .orElseThrow(() -> new IllegalArgumentException("User not found"));
                String context = user.getPrimaryRole() == RoleType.EXTERNAL_STUDENT
                                ? "INDEPENDENT_EXTERNAL"
                                : user.getPrimaryRole().name();
                return new AuthResponse(null, user.getId(), user.getFullName(), user.getEmail(), user.getPrimaryRole(),
                                context, resolveInstituteId(user));
        }

        @Transactional
        public AuthResponse updateAccount(AuthPrincipal principal, UpdateAccountRequest req) {
                UserEntity user = userRepository.findForUpdateById(principal.userId())
                                .orElseThrow(() -> new IllegalArgumentException("User not found"));
                user.setFullName(req.fullName().strip());
                user.setUpdatedAt(Instant.now());
                return getCurrentUser(principal);
        }

        @Transactional
        public void changePassword(AuthPrincipal principal, ChangePasswordRequest req) {
                UserEntity user = userRepository.findForUpdateById(principal.userId())
                                .orElseThrow(() -> new IllegalArgumentException("User not found"));
                if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
                        throw new IllegalArgumentException("Current password is incorrect");
                }
                if (req.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
                        throw new IllegalArgumentException("New password exceeds 72 UTF-8 bytes");
                }
                user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
                user.setUpdatedAt(Instant.now());
        }

        private Long resolveInstituteId(UserEntity user) {
                if (user.getPrimaryRole() == RoleType.INSTITUTE_ADMIN) {
                        return instituteRepository.findFirstByPrimaryAdminUserId(user.getId())
                                        .map(InstituteEntity::getId)
                                        .orElse(null);
                }
                if (user.getPrimaryRole() == RoleType.INSTITUTE_STUDENT) {
                        return enrollmentRepository.findByUserIdAndStatus(user.getId(), "ACTIVE").stream()
                                        .findFirst()
                                        .map(InstituteEnrollmentEntity::getInstituteId)
                                        .orElse(null);
                }
                if (user.getPrimaryRole() == RoleType.INSTITUTE_TEACHER) {
                        return facultyRepository.findFirstByUserIdAndStatus(user.getId(), "ACTIVE")
                                        .map(InstituteFacultyEntity::getInstituteId)
                                        .or(() -> instituteRepository.findFirstByPrimaryAdminUserId(user.getId())
                                                        .map(InstituteEntity::getId))
                                        .orElse(null);
                }
                return null;
        }

        /**
         * REG-04: External student registers directly with zero default/fake institute
         * attachment.
         */
        @Transactional
        public AuthResponse registerExternalStudent(ExternalStudentSignupRequest req) {
                if (userRepository.existsByEmailIgnoreCase(req.email().trim())) {
                        throw new IllegalStateException("An account with this email already exists");
                }
                if (req.phone() != null && !req.phone().isBlank() && userRepository.existsByPhone(req.phone().trim())) {
                        throw new IllegalStateException("An account with this phone already exists");
                }

                UserEntity user = userRepository.save(UserEntity.builder()
                                .email(req.email().trim().toLowerCase())
                                .phone(req.phone() != null && !req.phone().isBlank() ? req.phone().trim() : null)
                                .passwordHash(passwordEncoder.encode(req.password()))
                                .fullName(req.fullName().trim())
                                .primaryRole(RoleType.EXTERNAL_STUDENT)
                                .status("ACTIVE")
                                .build());

                studentProfileRepository.save(StudentProfileEntity.builder()
                                .userId(user.getId())
                                .boardName(req.boardName())
                                .classLevel(req.classLevel())
                                .targetExamCode(req.targetExamCode())
                                .build());

                externalProfileRepository.save(ExternalCustomerProfileEntity.builder()
                                .userId(user.getId())
                                .status("ACTIVE")
                                .verifiedAt(Instant.now())
                                .build());

                auditLogRepository.save(AuditLogEntity.builder()
                                .actorUserId(user.getId())
                                .actorRole(RoleType.EXTERNAL_STUDENT.name())
                                .actionType("EXTERNAL_STUDENT_REGISTERED")
                                .scope("External")
                                .detail("Independent external student registered: " + user.getEmail())
                                .build());

                String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getPrimaryRole());
                return new AuthResponse(token, user.getId(), user.getFullName(), user.getEmail(), user.getPrimaryRole(),
                                "INDEPENDENT_EXTERNAL", null);
        }

        /**
         * REG-01: Institute registers and enters PENDING_VERIFICATION until Platform
         * Admin approves.
         */
        @Transactional
        public InstituteOnboardingResponse registerInstitute(InstituteOnboardingRequest req) {
                if (userRepository.existsByEmailIgnoreCase(req.adminEmail().trim())) {
                        throw new IllegalStateException("Admin email is already registered");
                }

                UserEntity adminUser = userRepository.save(UserEntity.builder()
                                .email(req.adminEmail().trim().toLowerCase())
                                .phone(req.adminPhone() != null && !req.adminPhone().isBlank() ? req.adminPhone().trim()
                                                : null)
                                .passwordHash(passwordEncoder.encode(req.password()))
                                .fullName(req.adminFullName().trim())
                                .primaryRole(RoleType.INSTITUTE_ADMIN)
                                .status("ACTIVE")
                                .build());

                InstituteEntity institute = instituteRepository.save(InstituteEntity.builder()
                                .name(req.instituteName().trim())
                                .city(req.city().trim())
                                .primaryAdminUserId(adminUser.getId())
                                .status("PENDING_VERIFICATION")
                                .pricingModel(req.pricingModel().trim().toUpperCase())
                                .seatLimit(100)
                                .build());

                branchRepository.save(InstituteBranchEntity.builder()
                                .instituteId(institute.getId())
                                .name(req.primaryBranchName().trim())
                                .city(req.city().trim())
                                .isActive(true)
                                .build());

                auditLogRepository.save(AuditLogEntity.builder()
                                .actorUserId(adminUser.getId())
                                .actorRole(RoleType.INSTITUTE_ADMIN.name())
                                .actionType("INSTITUTE_REGISTRATION_SUBMITTED")
                                .scope("Institute")
                                .detail("Institute submitted for verification: " + institute.getName())
                                .build());

                return new InstituteOnboardingResponse(
                                institute.getId(),
                                institute.getName(),
                                institute.getStatus(),
                                "Institute submitted. Student enrollment and paid exams remain locked until Platform Admin approval.");
        }
}
