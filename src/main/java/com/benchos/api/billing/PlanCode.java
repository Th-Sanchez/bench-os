package com.benchos.api.billing;

import java.util.EnumSet;
import java.util.Set;

/**
 * Commercial plan tiers offered by BenchOS (aligned with benchos.app.br).
 */
public enum PlanCode {
    TRIAL(5, 0, EnumSet.allOf(PlanFeature.class)),
    SOLO(1, 4900, EnumSet.noneOf(PlanFeature.class)),
    TEAM(5, 9900, EnumSet.allOf(PlanFeature.class)),
    CUSTOM(25, 0, EnumSet.allOf(PlanFeature.class));

    private final int defaultMaxActiveUsers;
    private final int monthlyPriceCents;
    private final Set<PlanFeature> includedFeatures;

    PlanCode(int defaultMaxActiveUsers, int monthlyPriceCents, Set<PlanFeature> includedFeatures) {
        this.defaultMaxActiveUsers = defaultMaxActiveUsers;
        this.monthlyPriceCents = monthlyPriceCents;
        this.includedFeatures = Set.copyOf(includedFeatures);
    }

    public int defaultMaxActiveUsers() {
        return defaultMaxActiveUsers;
    }

    public int monthlyPriceCents() {
        return monthlyPriceCents;
    }

    public Set<PlanFeature> includedFeatures() {
        return includedFeatures;
    }

    public boolean includes(PlanFeature feature) {
        return includedFeatures.contains(feature);
    }
}
