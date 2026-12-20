package com.dinaxis.ttbackend.model.dto;

import com.dinaxis.ttbackend.model.StockMovementReason;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.sql.Timestamp;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockMovementResponseDTO {

    private Integer id;
    private Integer productId;
    private String productName;
    private Integer delta;
    private StockMovementReason reason;
    private String note;
    // Set for SALE and CANCEL.
    private Integer orderId;
    private Integer subOrderId;
    private Timestamp createdAt;
    private String createdBy;
}
