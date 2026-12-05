package com.mahaveer.examination.controller;

import com.mahaveer.examination.dto.AiUsageDtos.AllowanceRequest;
import com.mahaveer.examination.dto.AiUsageDtos.Allowances;
import com.mahaveer.examination.dto.AiUsageDtos.PlatformBudget;
import com.mahaveer.examination.dto.AiUsageDtos.PlatformBudgetRequest;
import com.mahaveer.examination.dto.AiUsageDtos.Feature;
import com.mahaveer.examination.dto.AiUsageDtos.UsageReport;
import com.mahaveer.examination.service.AiUsageService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/admin/ai-usage")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
@RequiredArgsConstructor
public class AiUsageController {
    private final AiUsageService usage;

    @GetMapping
    public UsageReport report(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long instituteId,
            @RequestParam(required = false) String user,
            @RequestParam(required = false) Feature feature) {
        return usage.report(from, to, instituteId, user, feature);
    }

    @GetMapping("/allowances")
    public Allowances allowances() {
        return usage.allowances();
    }

    @PutMapping("/allowances/{instituteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveAllowance(@PathVariable long instituteId, @RequestBody AllowanceRequest request) {
        usage.saveAllowance(instituteId, request.monthlyTokens());
    }

    @GetMapping("/platform-budget")
    public PlatformBudget platformBudget() {
        return usage.platformBudget();
    }

    @PutMapping("/platform-budget")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void savePlatformBudget(@RequestBody PlatformBudgetRequest request) {
        usage.savePlatformBudget(request);
    }
}
