package com.dinaxis.ttbackend.model.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OpenSessionRequestDTO {

    @NotNull(message = "Opening cash cannot be null")
    @DecimalMin(value = "0.00", message = "Opening cash cannot be negative")
    private BigDecimal openingCash;
}
