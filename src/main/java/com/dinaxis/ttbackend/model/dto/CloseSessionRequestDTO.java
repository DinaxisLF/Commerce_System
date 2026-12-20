package com.dinaxis.ttbackend.model.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CloseSessionRequestDTO {

    @NotNull(message = "Counted cash cannot be null")
    @DecimalMin(value = "0.00", message = "Counted cash cannot be negative")
    private BigDecimal countedCash;

    @Size(max = 255, message = "Notes cannot exceed 255 characters")
    private String notes;
}
