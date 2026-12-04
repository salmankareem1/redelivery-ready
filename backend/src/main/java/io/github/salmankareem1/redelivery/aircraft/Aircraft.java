package io.github.salmankareem1.redelivery.aircraft;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * An aircraft in the lessor's portfolio that will be redelivered.
 * All data in this project is synthetic.
 */
@Entity
@Table(name = "aircraft")
public class Aircraft {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Manufacturer serial number (MSN), unique per aircraft. */
    @Column(nullable = false, unique = true)
    private String msn;

    @Column(nullable = false)
    private String aircraftType;

    /** Fictional lessee name. */
    @Column(nullable = false)
    private String lessee;

    /** Contracted scheduled redelivery date (CSRD). */
    @Column(nullable = false)
    private LocalDate scheduledRedeliveryDate;

    protected Aircraft() {
        // for JPA
    }

    public Aircraft(String msn, String aircraftType, String lessee, LocalDate scheduledRedeliveryDate) {
        this.msn = msn;
        this.aircraftType = aircraftType;
        this.lessee = lessee;
        this.scheduledRedeliveryDate = scheduledRedeliveryDate;
    }

    public Long getId() { return id; }
    public String getMsn() { return msn; }
    public String getAircraftType() { return aircraftType; }
    public String getLessee() { return lessee; }
    public LocalDate getScheduledRedeliveryDate() { return scheduledRedeliveryDate; }
}
