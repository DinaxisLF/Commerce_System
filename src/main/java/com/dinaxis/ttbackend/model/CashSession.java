package com.dinaxis.ttbackend.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.sql.Timestamp;

// One register shift (corte de caja). Only one can be OPEN at a time.
@Entity
@Table(name = "cash_sessions")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CashSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private CashSessionStatus status = CashSessionStatus.OPEN;

    @Column(nullable = false, name = "opened_at")
    private Timestamp openedAt = new Timestamp(System.currentTimeMillis());

    @Column(name = "closed_at")
    private Timestamp closedAt;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal openingCash;

    // Filled when the session is closed.
    @Column(precision = 10, scale = 2)
    private BigDecimal expectedCash;

    @Column(precision = 10, scale = 2)
    private BigDecimal countedCash;

    // counted - expected: negative means cash is missing.
    @Column(precision = 10, scale = 2)
    private BigDecimal difference;

    private String notes;

    @ManyToOne(optional = false)
    @JoinColumn(name = "opened_by", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private AppUser openedBy;

    // Set when the session is closed.
    @ManyToOne
    @JoinColumn(name = "closed_by")
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private AppUser closedBy;
}
