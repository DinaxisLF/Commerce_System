package com.dinaxis.ttbackend.model.dto;

import com.dinaxis.ttbackend.model.CashSessionStatus;
import com.dinaxis.ttbackend.model.PaymentMethod;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Map;

@Data
@NoArgsConstructor
public class CashSessionResponseDTO {

    private Integer id;
    private CashSessionStatus status;
    private Timestamp openedAt;
    private Timestamp closedAt;
    private BigDecimal openingCash;
    private Map<PaymentMethod, BigDecimal> salesByPaymentMethod;
    private Map<PaymentMethod, BigDecimal> outcomesByPaymentMethod;
    // opening + cash in - cash out. Live while OPEN, frozen at close.
    private BigDecimal expectedCash;
    private BigDecimal countedCash;
    private BigDecimal difference;
    private String notes;
    private String openedBy;
    private String closedBy;
}
