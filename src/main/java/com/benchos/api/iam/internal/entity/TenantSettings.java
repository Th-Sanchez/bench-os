package com.benchos.api.iam.internal.entity;

import com.benchos.api.iam.CommissionBasis;
import com.benchos.api.iam.WorkingDaysCalculator;
import com.benchos.api.shared.exception.BusinessRuleException;
import com.benchos.api.shared.pix.PixBrCodeGenerator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.net.URI;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "tenant_settings")
public class TenantSettings {

    public static final BigDecimal DEFAULT_LABOR_COST = BigDecimal.ZERO.setScale(2);
    public static final int DEFAULT_ESTIMATED_DAYS = 3;
    public static final String DEFAULT_WORKING_DAYS_RAW = "MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY";
    public static final int DEFAULT_ABANDONMENT_DAYS = 180;
    public static final boolean DEFAULT_DELIVERY_SIGNATURE_ENABLED = false;
    public static final String DEFAULT_WHATSAPP_INTAKE_TEMPLATE =
            "Olá {customerName}! Registramos sua OS #{orderNumber}:\n{appliances}\nAcompanhe o andamento em tempo real: {trackingUrl}";
    public static final String DEFAULT_WHATSAPP_QUOTE_TEMPLATE =
            "Olá {customerName}! Segue o orçamento da OS #{orderNumber}:\n{appliances}\nTotal: {totalPrice}\nAprove ou acompanhe por aqui: {trackingUrl}";
    public static final String DEFAULT_WHATSAPP_READY_TEMPLATE =
            "Olá {customerName}! Seus aparelhos da OS #{orderNumber} estão prontos para retirada:\n{appliances}\nTotal: {totalPrice}\nDetalhes: {trackingUrl}";

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "default_labor_cost", nullable = false, precision = 10, scale = 2)
    private BigDecimal defaultLaborCost;

    @Column(name = "default_estimated_days", nullable = false)
    private int defaultEstimatedDays;

    @Column(name = "working_days", nullable = false, length = 64)
    private String workingDays;

    @Column(name = "daily_repair_capacity")
    private Integer dailyRepairCapacity;

    @Column(name = "abandonment_days", nullable = false)
    private int abandonmentDays;

    @Column(name = "whatsapp_intake_template", columnDefinition = "TEXT")
    private String whatsappIntakeTemplate;

    @Column(name = "whatsapp_quote_template", columnDefinition = "TEXT")
    private String whatsappQuoteTemplate;

    @Column(name = "whatsapp_ready_template", columnDefinition = "TEXT")
    private String whatsappReadyTemplate;

    @Column(name = "custom_appliance_types", columnDefinition = "TEXT")
    private String customApplianceTypes;

    @Column(name = "google_review_url", length = 500)
    private String googleReviewUrl;

    @Column(name = "delivery_signature_enabled", nullable = false)
    private boolean deliverySignatureEnabled;

    @Column(name = "intake_checklist_templates", columnDefinition = "TEXT")
    private String intakeChecklistTemplates;

    @Column(name = "pix_key", length = 120)
    private String pixKey;

    @Column(name = "pix_receiver_name", length = 60)
    private String pixReceiverName;

    @Column(name = "pix_receiver_city", length = 60)
    private String pixReceiverCity;

    @Column(name = "shop_logo_data_url", columnDefinition = "TEXT")
    private String shopLogoDataUrl;

    @Column(name = "shop_address", length = 300)
    private String shopAddress;

    @Column(name = "business_hours", length = 200)
    private String businessHours;

    @Column(name = "warranty_terms", columnDefinition = "TEXT")
    private String warrantyTerms;

    @Column(name = "care_tips_templates", columnDefinition = "TEXT")
    private String careTipsTemplates;

    @Column(name = "technician_assignment_enabled", nullable = false)
    private boolean technicianAssignmentEnabled;

    @Enumerated(EnumType.STRING)
    @Column(name = "commission_basis", nullable = false, length = 20)
    private CommissionBasis commissionBasis;

    protected TenantSettings() {
    }

    public static TenantSettings defaultsFor(UUID tenantId) {
        TenantSettings settings = new TenantSettings();
        settings.tenantId = tenantId;
        settings.defaultLaborCost = DEFAULT_LABOR_COST;
        settings.defaultEstimatedDays = DEFAULT_ESTIMATED_DAYS;
        settings.workingDays = DEFAULT_WORKING_DAYS_RAW;
        settings.dailyRepairCapacity = null;
        settings.abandonmentDays = DEFAULT_ABANDONMENT_DAYS;
        settings.whatsappIntakeTemplate = DEFAULT_WHATSAPP_INTAKE_TEMPLATE;
        settings.whatsappQuoteTemplate = DEFAULT_WHATSAPP_QUOTE_TEMPLATE;
        settings.whatsappReadyTemplate = DEFAULT_WHATSAPP_READY_TEMPLATE;
        settings.customApplianceTypes = null;
        settings.googleReviewUrl = null;
        settings.deliverySignatureEnabled = DEFAULT_DELIVERY_SIGNATURE_ENABLED;
        settings.intakeChecklistTemplates = null;
        settings.pixKey = null;
        settings.pixReceiverName = null;
        settings.pixReceiverCity = null;
        settings.shopLogoDataUrl = null;
        settings.shopAddress = null;
        settings.businessHours = null;
        settings.warrantyTerms = null;
        settings.careTipsTemplates = null;
        settings.technicianAssignmentEnabled = false;
        settings.commissionBasis = CommissionBasis.LABOR_ONLY;
        return settings;
    }

    public void update(
            BigDecimal defaultLaborCost,
            int defaultEstimatedDays,
            int abandonmentDays,
            String whatsappIntakeTemplate,
            String whatsappQuoteTemplate,
            String whatsappReadyTemplate
    ) {
        update(
                defaultLaborCost,
                defaultEstimatedDays,
                abandonmentDays,
                whatsappIntakeTemplate,
                whatsappQuoteTemplate,
                whatsappReadyTemplate,
                null,
                null
        );
    }

    public void update(
            BigDecimal defaultLaborCost,
            int defaultEstimatedDays,
            int abandonmentDays,
            String whatsappIntakeTemplate,
            String whatsappQuoteTemplate,
            String whatsappReadyTemplate,
            String googleReviewUrl
    ) {
        update(
                defaultLaborCost,
                defaultEstimatedDays,
                abandonmentDays,
                whatsappIntakeTemplate,
                whatsappQuoteTemplate,
                whatsappReadyTemplate,
                googleReviewUrl,
                null
        );
    }

    public void update(
            BigDecimal defaultLaborCost,
            int defaultEstimatedDays,
            int abandonmentDays,
            String whatsappIntakeTemplate,
            String whatsappQuoteTemplate,
            String whatsappReadyTemplate,
            String googleReviewUrl,
            Boolean deliverySignatureEnabled
    ) {
        update(
                defaultLaborCost,
                defaultEstimatedDays,
                abandonmentDays,
                whatsappIntakeTemplate,
                whatsappQuoteTemplate,
                whatsappReadyTemplate,
                googleReviewUrl,
                deliverySignatureEnabled,
                null,
                null,
                null
        );
    }

    public void update(
            BigDecimal defaultLaborCost,
            int defaultEstimatedDays,
            int abandonmentDays,
            String whatsappIntakeTemplate,
            String whatsappQuoteTemplate,
            String whatsappReadyTemplate,
            String googleReviewUrl,
            Boolean deliverySignatureEnabled,
            String pixKey,
            String pixReceiverName,
            String pixReceiverCity
    ) {
        this.defaultLaborCost = defaultLaborCost;
        this.defaultEstimatedDays = defaultEstimatedDays;
        this.abandonmentDays = abandonmentDays;
        if (whatsappIntakeTemplate != null) {
            this.whatsappIntakeTemplate = whatsappIntakeTemplate;
        }
        this.whatsappQuoteTemplate = whatsappQuoteTemplate;
        if (whatsappReadyTemplate != null) {
            this.whatsappReadyTemplate = whatsappReadyTemplate;
        }
        if (googleReviewUrl != null) {
            this.googleReviewUrl = normalizeAndValidateUrl(googleReviewUrl);
        }
        if (deliverySignatureEnabled != null) {
            this.deliverySignatureEnabled = deliverySignatureEnabled;
        }
        if (pixKey != null) {
            this.pixKey = PixBrCodeGenerator.normalizeAndValidatePixKey(pixKey);
        }
        if (pixReceiverName != null) {
            this.pixReceiverName = normalizeOptionalText(pixReceiverName, 60, "Pix receiver name");
        }
        if (pixReceiverCity != null) {
            this.pixReceiverCity = normalizeOptionalText(pixReceiverCity, 60, "Pix receiver city");
        }
    }

    public void updateTechnicianCommissionSettings(
            Boolean technicianAssignmentEnabled,
            CommissionBasis commissionBasis
    ) {
        if (technicianAssignmentEnabled != null) {
            this.technicianAssignmentEnabled = technicianAssignmentEnabled;
        }
        if (commissionBasis != null) {
            this.commissionBasis = commissionBasis;
        }
    }

    public List<DayOfWeek> getWorkingDaysList() {
        if (this.workingDays == null || this.workingDays.isBlank()) {
            return WorkingDaysCalculator.DEFAULT_WORKING_DAYS;
        }
        Set<DayOfWeek> parsed = EnumSet.noneOf(DayOfWeek.class);
        for (String token : this.workingDays.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                try {
                    parsed.add(DayOfWeek.valueOf(trimmed.toUpperCase()));
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed legacy values and keep valid entries
                }
            }
        }
        return parsed.isEmpty() ? WorkingDaysCalculator.DEFAULT_WORKING_DAYS : List.copyOf(parsed);
    }

    public void updateWorkingDays(List<DayOfWeek> requestedDays) {
        if (requestedDays == null) {
            return;
        }
        Set<DayOfWeek> normalized = EnumSet.noneOf(DayOfWeek.class);
        for (DayOfWeek day : requestedDays) {
            if (day != null) {
                normalized.add(day);
            }
        }
        if (normalized.isEmpty()) {
            throw new BusinessRuleException("At least one working day must be selected");
        }
        this.workingDays = normalized.stream()
                .map(DayOfWeek::name)
                .collect(Collectors.joining(","));
    }

    public Integer getDailyRepairCapacity() {
        return dailyRepairCapacity;
    }

    public void updateDailyRepairCapacity(Integer requestedCapacity, Boolean clearCapacity) {
        if (Boolean.TRUE.equals(clearCapacity)) {
            this.dailyRepairCapacity = null;
            return;
        }
        if (requestedCapacity == null) {
            return;
        }
        if (requestedCapacity < 1) {
            throw new BusinessRuleException("Daily repair capacity must be at least 1");
        }
        this.dailyRepairCapacity = requestedCapacity;
    }

    private static String normalizeOptionalText(String raw, int maxLength, String fieldName) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new BusinessRuleException(fieldName + " must be at most " + maxLength + " characters");
        }
        return trimmed;
    }

    private static String normalizeAndValidateUrl(String rawUrl) {
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > 500) {
            throw new BusinessRuleException("Google review URL must be at most 500 characters");
        }
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))
                    || host == null || host.isBlank()) {
                throw new BusinessRuleException("Google review URL must be a valid http(s) URL");
            }
            return trimmed;
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("Google review URL must be a valid http(s) URL");
        }
    }

    public List<String> getCustomApplianceTypeList() {
        if (this.customApplianceTypes == null || this.customApplianceTypes.isBlank()) {
            return List.of();
        }
        return Arrays.stream(this.customApplianceTypes.split("\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public void addCustomApplianceType(String rawName) {
        String normalized = rawName == null ? "" : rawName.trim();
        if (normalized.isEmpty()) {
            return;
        }
        List<String> current = new ArrayList<>(getCustomApplianceTypeList());
        boolean exists = current.stream().anyMatch(item -> item.equalsIgnoreCase(normalized));
        if (!exists) {
            current.add(normalized);
            this.customApplianceTypes = String.join("\n", current);
        }
    }

    public void removeCustomApplianceType(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return;
        }
        String target = rawName.trim();
        List<String> updated = getCustomApplianceTypeList().stream()
                .filter(item -> !item.equalsIgnoreCase(target))
                .toList();
        this.customApplianceTypes = updated.isEmpty() ? null : String.join("\n", updated);
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public BigDecimal getDefaultLaborCost() {
        return defaultLaborCost;
    }

    public int getDefaultEstimatedDays() {
        return defaultEstimatedDays;
    }

    public int getAbandonmentDays() {
        return abandonmentDays;
    }

    public String getWhatsappIntakeTemplate() {
        return whatsappIntakeTemplate;
    }

    public String getWhatsappQuoteTemplate() {
        return whatsappQuoteTemplate;
    }

    public String getWhatsappReadyTemplate() {
        return whatsappReadyTemplate;
    }

    public String getGoogleReviewUrl() {
        return googleReviewUrl;
    }

    public boolean isDeliverySignatureEnabled() {
        return deliverySignatureEnabled;
    }

    public Map<String, List<String>> getIntakeChecklistTemplateMap() {
        return IntakeChecklistTemplateCodec.decodeOrDefault(this.intakeChecklistTemplates);
    }

    public void updateIntakeChecklistTemplates(Map<String, List<String>> templates) {
        this.intakeChecklistTemplates = IntakeChecklistTemplateCodec.encodeAndValidate(templates);
    }

    public void resetIntakeChecklistTemplates() {
        this.intakeChecklistTemplates = null;
    }

    public String getPixKey() {
        return pixKey;
    }

    public String getPixReceiverName() {
        return pixReceiverName;
    }

    public String getPixReceiverCity() {
        return pixReceiverCity;
    }

    public String getShopLogoDataUrl() {
        return shopLogoDataUrl;
    }

    public String getShopAddress() {
        return shopAddress;
    }

    public String getBusinessHours() {
        return businessHours;
    }

    public String getWarrantyTerms() {
        return warrantyTerms;
    }

    public Map<String, List<String>> getCareTipsTemplateMap() {
        return CareTipsTemplateCodec.decodeOrDefault(this.careTipsTemplates);
    }

    public void updateCareTipsTemplates(Map<String, List<String>> templates) {
        this.careTipsTemplates = CareTipsTemplateCodec.encodeAndValidate(templates);
    }

    public void resetCareTipsTemplates() {
        this.careTipsTemplates = null;
    }

    public boolean isTechnicianAssignmentEnabled() {
        return technicianAssignmentEnabled;
    }

    public CommissionBasis getCommissionBasis() {
        return commissionBasis != null ? commissionBasis : CommissionBasis.LABOR_ONLY;
    }

    public void updateBranding(
            String shopLogoDataUrl,
            Boolean clearLogo,
            String shopAddress,
            String businessHours,
            String warrantyTerms
    ) {
        if (Boolean.TRUE.equals(clearLogo)) {
            this.shopLogoDataUrl = null;
        } else if (shopLogoDataUrl != null) {
            this.shopLogoDataUrl = ShopLogoValidator.normalizeAndValidate(shopLogoDataUrl);
        }
        if (shopAddress != null) {
            this.shopAddress = normalizeOptionalText(shopAddress, 300, "Shop address");
        }
        if (businessHours != null) {
            this.businessHours = normalizeOptionalText(businessHours, 200, "Business hours");
        }
        if (warrantyTerms != null) {
            this.warrantyTerms = normalizeOptionalText(warrantyTerms, 3000, "Warranty terms");
        }
    }
}
