package com.mahaveer.examination.controller;

import com.mahaveer.examination.entity.ExamEntitlementEntity;
import com.mahaveer.examination.entity.ExternalOrderEntity;
import com.mahaveer.examination.entity.ExternalProductPlanEntity;
import com.mahaveer.examination.entity.InstituteInvoiceEntity;
import com.mahaveer.examination.entity.PaymentEntity;
import com.mahaveer.examination.security.AuthPrincipal;
import com.mahaveer.examination.service.BillingService;
import com.mahaveer.examination.dto.PhaseDtos.*;
import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService service;

    @GetMapping("/external/products")
    public List<ExternalProductPlanEntity> listExternalProducts() {
        return service.listExternalProducts();
    }

    @PostMapping("/external/products")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ExternalProductPlanEntity createExternalProduct(@Valid @RequestBody CreateExternalProductRequest request) {
        return service.createExternalProduct(request);
    }

    @GetMapping("/external/orders/me")
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public List<ExternalOrderEntity> myOrders(
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listMyExternalOrders(principal.userId());
    }

    @GetMapping("/external/entitlements/me")
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public List<ExamEntitlementEntity> myEntitlements(
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.listMyEntitlements(principal.userId());
    }

    @PostMapping("/external/orders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public ExternalOrderEntity createOrder(
            @Valid @RequestBody CreateExternalOrderRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.createExternalOrder(request, principal);
    }

    @GetMapping("/admin/invoices")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<InstituteInvoiceEntity> listAllInvoices() {
        return service.listAllInvoices();
    }

    @GetMapping("/admin/external-orders")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<ExternalOrderEntity> listAllExternalOrders() {
        return service.listAllExternalOrders();
    }

    @GetMapping("/admin/monthly-revenue")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<MonthlyRevenue> monthlyRevenue() {
        return service.monthlyRevenue();
    }

    @GetMapping("/gateway/public-config")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> publicGatewayConfig() {
        return service.getPublicGatewayConfig();
    }

    @GetMapping("/admin/gateway-config")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public Map<String, Object> adminGatewayConfig() {
        return service.getAdminGatewayConfig();
    }

    @PutMapping("/admin/gateway-config")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public Map<String, Object> updateGatewayConfig(
            @Valid @RequestBody UpdateGatewayConfigRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.updateGatewayConfig(request, principal);
    }

    @PostMapping("/external/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public Map<String, Object> initiateCheckout(
            @Valid @RequestBody CreateExternalOrderRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.initiateExternalCheckout(request, principal);
    }

    @PostMapping("/external/verify")
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public PaymentEntity verifyCheckout(@Valid @RequestBody VerifyGatewayPaymentRequest request,
                                        @AuthenticationPrincipal AuthPrincipal principal) {
        return service.verifyExternalGatewayPayment(request, principal);
    }

    @PostMapping("/external/tests/{testId}/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('EXTERNAL_STUDENT')")
    public Map<String, Object> initiateExamCheckout(@PathVariable Long testId,
                                                      @AuthenticationPrincipal AuthPrincipal principal) {
        return service.initiateExamCheckout(testId, principal);
    }

    @PostMapping("/webhooks/razorpay")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void handleSignedWebhook(
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestBody byte[] body
    ) {
        service.handleRazorpayWebhook(body, signature);
    }

    @GetMapping("/institutes/{instituteId}/invoices")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public List<InstituteInvoiceEntity> listInvoices(@PathVariable Long instituteId,
                                                     @AuthenticationPrincipal AuthPrincipal principal) {
        return service.listInstituteInvoices(instituteId, principal);
    }

    @PostMapping("/institutes/{instituteId}/invoices/generate")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public InstituteInvoiceEntity generateInvoice(
            @PathVariable Long instituteId,
            @Valid @RequestBody GenerateInstituteInvoiceRequest request
    ) {
        return service.generateInstituteInvoice(instituteId, request);
    }

    @PostMapping("/institutes/{instituteId}/invoices/{invoiceNumber}/checkout")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public Map<String, Object> initiateInvoiceCheckout(
            @PathVariable Long instituteId,
            @PathVariable String invoiceNumber,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.initiateInstituteInvoiceCheckout(instituteId, invoiceNumber, principal);
    }

    @PostMapping("/institutes/{instituteId}/invoices/{invoiceNumber}/verify")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN', 'INSTITUTE_ADMIN')")
    public InstituteInvoiceEntity verifyInvoicePayment(
            @PathVariable Long instituteId,
            @PathVariable String invoiceNumber,
            @Valid @RequestBody VerifyGatewayPaymentRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return service.verifyInstituteInvoicePayment(instituteId, invoiceNumber, request, principal);
    }
}
