package edu.neu.portfolio.orders;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SubmitOrderRequest(
        @NotBlank @Size(max = 64) String productId,
        @NotNull @Min(1) Integer version,
        @NotBlank @Size(max = 64) String idempotencyKey,
        @Size(max = 10) List<@NotBlank String> confirmedCodes) {
}
