package com.dinaxis.ttbackend.model.dto;

import com.dinaxis.ttbackend.model.StockMovementReason;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockAdjustmentRequestDTO {

    // Positive adds stock, negative removes it. RESTOCK must be positive, WASTE negative.
    @NotNull(message = "Delta cannot be null")
    private Integer delta;

    // RESTOCK, WASTE or ADJUSTMENT. SALE and CANCEL are recorded by orders only.
    @NotNull(message = "Reason cannot be null")
    private StockMovementReason reason;

    @Size(max = 255, message = "Note cannot exceed 255 characters")
    private String note;
}
