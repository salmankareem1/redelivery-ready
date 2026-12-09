package io.github.salmankareem1.redelivery.aircraft;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    /** Aircraft model, e.g. A320-200. */
    @Column(nullable = false)
    private String model;

    @Column(nullable = false)
    private String manufacturer;

    @Column(nullable = false)
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private Integer yearOfManufacture;

    /** Fictional lessee name. */
    @Column(nullable = false)
    private String lessee;

    @Column(nullable = false)
    private LocalDate leaseStartDate;

    /** Contracted scheduled redelivery date (CSRD). */
    @Column(nullable = false)
    private LocalDate scheduledRedeliveryDate;

    protected Aircraft() {
        // for JPA
    }

    public Aircraft(String msn, String model, String manufacturer, Integer yearOfManufacture,
                    String lessee, LocalDate leaseStartDate, LocalDate scheduledRedeliveryDate) {
        this.msn = msn;
        this.model = model;
        this.manufacturer = manufacturer;
        this.yearOfManufacture = yearOfManufacture;
        this.lessee = lessee;
        this.leaseStartDate = leaseStartDate;
        this.scheduledRedeliveryDate = scheduledRedeliveryDate;
    }

    public Long getId() { return id; }
    public String getMsn() { return msn; }
    public String getModel() { return model; }
    public String getManufacturer() { return manufacturer; }
    public Integer getYearOfManufacture() { return yearOfManufacture; }
    public String getLessee() { return lessee; }
    public LocalDate getLeaseStartDate() { return leaseStartDate; }
    public LocalDate getScheduledRedeliveryDate() { return scheduledRedeliveryDate; }
}
