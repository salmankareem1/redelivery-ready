package io.github.salmankareem1.redelivery.parts;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * An engine, landing gear leg or APU: a major assembly that contains life-limited parts.
 * An asset that is off-wing (e.g. at a workshop) has no aircraft and no position.
 */
@Entity
@Table(name = "asset")
public class Asset {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id")
    private Aircraft aircraft;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AssetType assetType;

    @Enumerated(EnumType.STRING)
    private AssetPosition position;

    @Column(nullable = false)
    private String manufacturer;

    @Column(nullable = false)
    private String model;

    /** Latest known thrust rating (engines only). The rating at a given date is on the status sheet. */
    private String thrustRating;

    @Column(nullable = false)
    private String serialNumber;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    private Integer yearOfManufacture;

    protected Asset() {
        // for JPA
    }

    public Asset(Aircraft aircraft, AssetType assetType, AssetPosition position, String manufacturer,
                 String model, String thrustRating, String serialNumber, Integer yearOfManufacture) {
        this.aircraft = aircraft;
        this.assetType = assetType;
        this.position = position;
        this.manufacturer = manufacturer;
        this.model = model;
        this.thrustRating = thrustRating;
        this.serialNumber = serialNumber;
        this.yearOfManufacture = yearOfManufacture;
    }

    public Long getId() { return id; }
    public Aircraft getAircraft() { return aircraft; }
    public AssetType getAssetType() { return assetType; }
    public AssetPosition getPosition() { return position; }
    public String getManufacturer() { return manufacturer; }
    public String getModel() { return model; }
    public String getThrustRating() { return thrustRating; }
    public String getSerialNumber() { return serialNumber; }
    public Integer getYearOfManufacture() { return yearOfManufacture; }
}
