package com.benchos.api.customer.internal.entity;

import com.benchos.api.shared.exception.BusinessRuleException;
import com.benchos.api.shared.id.UuidV7Generator;
import com.benchos.api.shared.tenant.TenantAwareEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "customers")
public class Customer extends TenantAwareEntity {

    private static final int MIN_PHONE_DIGITS = 8;
    private static final int MAX_PHONE_DIGITS = 20;

    @Id
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(length = 30)
    private String document;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "zip_code", length = 12)
    private String zipCode;

    @Column(length = 160)
    private String street;

    @Column(name = "street_number", length = 24)
    private String streetNumber;

    @Column(name = "address_complement", length = 120)
    private String addressComplement;

    @Column(length = 100)
    private String neighborhood;

    @Column(length = 100)
    private String city;

    @Column(length = 2)
    private String state;

    @Column
    private Double latitude;

    @Column
    private Double longitude;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Customer() {
    }

    public Customer(UUID tenantId, String name, String normalizedPhone, String document, String notes) {
        this(tenantId, name, normalizedPhone, document, notes, null, null, null, null, null, null, null, null, null);
    }

    public Customer(
            UUID tenantId,
            String name,
            String normalizedPhone,
            String document,
            String notes,
            String zipCode,
            String street,
            String streetNumber,
            String addressComplement,
            String neighborhood,
            String city,
            String state,
            Double latitude,
            Double longitude
    ) {
        super(tenantId);
        this.id = UuidV7Generator.next();
        this.name = name.trim();
        this.phone = normalizedPhone;
        this.document = normalizeOptional(document);
        this.notes = normalizeOptional(notes);
        applyAddress(zipCode, street, streetNumber, addressComplement, neighborhood, city, state, latitude, longitude);
        this.createdAt = Instant.now();
    }

    public static String extractDigits(String rawValue) {
        if (rawValue == null) {
            return "";
        }
        return rawValue.replaceAll("\\D", "");
    }

    public static String normalizePhone(String rawPhone) {
        String digits = extractDigits(rawPhone);
        if (digits.length() < MIN_PHONE_DIGITS || digits.length() > MAX_PHONE_DIGITS) {
            throw new BusinessRuleException(
                    "Phone number must contain between " + MIN_PHONE_DIGITS + " and " + MAX_PHONE_DIGITS + " digits"
            );
        }
        return digits;
    }

    public void update(String name, String normalizedPhone, String document, String notes) {
        this.name = name.trim();
        this.phone = normalizedPhone;
        this.document = normalizeOptional(document);
        this.notes = normalizeOptional(notes);
    }

    public void update(
            String name,
            String normalizedPhone,
            String document,
            String notes,
            String zipCode,
            String street,
            String streetNumber,
            String addressComplement,
            String neighborhood,
            String city,
            String state,
            Double latitude,
            Double longitude
    ) {
        this.name = name.trim();
        this.phone = normalizedPhone;
        this.document = normalizeOptional(document);
        this.notes = normalizeOptional(notes);
        applyAddress(zipCode, street, streetNumber, addressComplement, neighborhood, city, state, latitude, longitude);
    }

    private void applyAddress(
            String rawZipCode,
            String rawStreet,
            String rawStreetNumber,
            String rawAddressComplement,
            String rawNeighborhood,
            String rawCity,
            String rawState,
            Double rawLatitude,
            Double rawLongitude
    ) {
        String nextZip = normalizeZipCode(rawZipCode);
        String nextStreet = normalizeOptional(rawStreet);
        String nextNumber = normalizeOptional(rawStreetNumber);
        String nextComplement = normalizeOptional(rawAddressComplement);
        String nextNeighborhood = normalizeOptional(rawNeighborhood);
        String nextCity = normalizeOptional(rawCity);
        String nextState = normalizeState(rawState);

        boolean addressChanged = !Objects.equals(this.zipCode, nextZip)
                || !Objects.equals(this.street, nextStreet)
                || !Objects.equals(this.streetNumber, nextNumber)
                || !Objects.equals(this.neighborhood, nextNeighborhood)
                || !Objects.equals(this.city, nextCity)
                || !Objects.equals(this.state, nextState);

        this.zipCode = nextZip;
        this.street = nextStreet;
        this.streetNumber = nextNumber;
        this.addressComplement = nextComplement;
        this.neighborhood = nextNeighborhood;
        this.city = nextCity;
        this.state = nextState;

        if (rawLatitude != null && rawLongitude != null) {
            validateCoordinates(rawLatitude, rawLongitude);
            this.latitude = rawLatitude;
            this.longitude = rawLongitude;
        } else if (addressChanged || !hasGeocodeableAddress()) {
            this.latitude = null;
            this.longitude = null;
        }
    }

    public void updateCoordinates(double latitude, double longitude) {
        validateCoordinates(latitude, longitude);
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public boolean hasCoordinates() {
        return this.latitude != null && this.longitude != null;
    }

    public boolean hasGeocodeableAddress() {
        return this.neighborhood != null
                || this.city != null
                || this.street != null
                || this.zipCode != null;
    }

    public String getFormattedAddress() {
        StringBuilder sb = new StringBuilder();
        if (this.street != null) {
            sb.append(this.street);
            if (this.streetNumber != null) {
                sb.append(", ").append(this.streetNumber);
            }
            if (this.addressComplement != null) {
                sb.append(" - ").append(this.addressComplement);
            }
        } else if (this.addressComplement != null) {
            sb.append(this.addressComplement);
        }
        if (this.neighborhood != null) {
            if (!sb.isEmpty()) {
                sb.append(" · ");
            }
            sb.append(this.neighborhood);
        }
        if (this.city != null) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(this.city);
            if (this.state != null) {
                sb.append(" - ").append(this.state);
            }
        } else if (this.state != null) {
            if (!sb.isEmpty()) {
                sb.append(" - ");
            }
            sb.append(this.state);
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    public void softDelete() {
        this.deletedAt = Instant.now();
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getPhone() {
        return phone;
    }

    public String getDocument() {
        return document;
    }

    public String getNotes() {
        return notes;
    }

    public String getZipCode() {
        return zipCode;
    }

    public String getStreet() {
        return street;
    }

    public String getStreetNumber() {
        return streetNumber;
    }

    public String getAddressComplement() {
        return addressComplement;
    }

    public String getNeighborhood() {
        return neighborhood;
    }

    public String getCity() {
        return city;
    }

    public String getState() {
        return state;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    private static void validateCoordinates(double lat, double lng) {
        if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
            throw new BusinessRuleException("Invalid geographic coordinates");
        }
    }

    private static String normalizeZipCode(String rawZipCode) {
        if (rawZipCode == null) {
            return null;
        }
        String digits = extractDigits(rawZipCode);
        if (digits.isEmpty()) {
            return null;
        }
        return digits.length() > 12 ? digits.substring(0, 12) : digits;
    }

    private static String normalizeState(String rawState) {
        String normalized = normalizeOptional(rawState);
        if (normalized == null) {
            return null;
        }
        String upper = normalized.toUpperCase(Locale.ROOT);
        return upper.length() > 2 ? upper.substring(0, 2) : upper;
    }

    private static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
