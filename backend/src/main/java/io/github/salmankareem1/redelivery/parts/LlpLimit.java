package io.github.salmankareem1.redelivery.parts;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One life limit of one LLP line, in one unit, as stated on the sheet.
 * A part can have several limits (e.g. cycles and calendar days), at most one per unit.
 * {@code remainingStated} is only what the document says; the real remaining life is calculated in code.
 */
@Entity
@Table(name = "llp_limit")
public class LlpLimit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "llp_record_id", nullable = false)
    private LlpRecord llpRecord;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LimitUnit limitUnit;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal limitValue;

    @Column(precision = 12, scale = 2)
    private BigDecimal usedValue;

    @Column(precision = 12, scale = 2)
    private BigDecimal remainingStated;

    /** Calendar limits only: the date the clock started (manufacture or last overhaul). */
    private LocalDate startDate;

    protected LlpLimit() {
        // for JPA
    }

    public LlpLimit(LlpRecord llpRecord, LimitUnit limitUnit, BigDecimal limitValue,
                    BigDecimal usedValue, BigDecimal remainingStated, LocalDate startDate) {
        this.llpRecord = llpRecord;
        this.limitUnit = limitUnit;
        this.limitValue = limitValue;
        this.usedValue = usedValue;
        this.remainingStated = remainingStated;
        this.startDate = startDate;
    }

    public Long getId() { return id; }
    public LlpRecord getLlpRecord() { return llpRecord; }
    public LimitUnit getLimitUnit() { return limitUnit; }
    public BigDecimal getLimitValue() { return limitValue; }
    public BigDecimal getUsedValue() { return usedValue; }
    public BigDecimal getRemainingStated() { return remainingStated; }
    public LocalDate getStartDate() { return startDate; }
}
