package com.mahaveer.examination.dto;

import com.mahaveer.examination.dto.AiDtos.GeneratedQuestionsResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AiCreditDtos {
    private AiCreditDtos() {}

    public record AccountSettings(boolean enabled, @Min(1) @Max(10000) int creditsPerQuestion) {}
    public record Grant(@NotNull UUID requestId, @Min(1) @Max(1000000000) int credits,
                        @NotBlank @Size(max = 200) String reason) {}
    public record PackRequest(@NotBlank @Size(max = 100) String name, @Min(1) @Max(1000000000) int credits,
                              @Min(1) @Max(999999999999L) long pricePaise) {}
    public record Pack(long id, String name, int credits, long pricePaise, boolean active) {}
    public record Purchase(@NotNull UUID requestId, @Min(1) long packId) {}
    public record Checkout(UUID requestId, long amountPaise, String currency, String gatewayOrderId,
                           String provider, String mode, String keyId, String packName, int credits) {}
    public record VerifyPurchase(@NotBlank String gatewayPaymentId, @NotBlank String gatewaySignature) {}
    public record PurchaseStatus(UUID requestId, String state, String packName, int credits, long amountPaise) {}
    public record Balance(boolean enabled, boolean available, int creditsPerQuestion, long balance, long held,
                          long spendable, long deficit, List<Entry> activity) {}
    public record Entry(long id, String type, long credits, String note, Instant recordedAt) {}
    public record Operation(UUID requestId, String state, GeneratedQuestionsResponse result) {}
}
