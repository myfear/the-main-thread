package com.themainthread.invoice;

import java.math.BigDecimal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record InvoiceDraft(
        @NotBlank @Size(max = 255) String vendor,
        @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount) {
}
