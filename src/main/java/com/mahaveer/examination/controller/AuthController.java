package com.mahaveer.examination.controller;

import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.AuthService;
import com.mahaveer.examination.dto.ApiDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public AuthResponse me(@AuthenticationPrincipal AuthPrincipal principal) {
        return authService.getCurrentUser(principal);
    }

    @PatchMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public AuthResponse updateAccount(@AuthenticationPrincipal AuthPrincipal principal,
                                      @Valid @RequestBody UpdateAccountRequest request) {
        return authService.updateAccount(principal, request);
    }

    @PostMapping("/me/password")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal AuthPrincipal principal,
                               @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(principal, request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/register/external")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse registerExternal(@Valid @RequestBody ExternalStudentSignupRequest request) {
        return authService.registerExternalStudent(request);
    }

    @PostMapping("/register/institute")
    @ResponseStatus(HttpStatus.CREATED)
    public InstituteOnboardingResponse registerInstitute(@Valid @RequestBody InstituteOnboardingRequest request) {
        return authService.registerInstitute(request);
    }
}
