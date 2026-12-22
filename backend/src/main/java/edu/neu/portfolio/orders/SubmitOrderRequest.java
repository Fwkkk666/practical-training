package edu.neu.portfolio.orders;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SubmitOrderRequest(
        @NotBlank @Size(max = 64) String productId,
        @NotBlank @Size(max = 64) String versionId,
        @NotBlank @Size(max = 64) String idempotencyKey,
        @Size(max = 10) List<@NotBlank String> confirmedCodes) {
}
