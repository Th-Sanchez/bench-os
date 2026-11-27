package com.benchos.api.billing;

/**
 * Plan-gated capabilities unlocked during Trial and on the Equipe (TEAM) tier.
 */
public enum PlanFeature {
    TECHNICIAN_COMMISSIONS("Técnico responsável e fechamento de comissões"),
    WORKSHOP_ANALYTICS("Painel de indicadores da oficina"),
    SHOP_BRANDING("Identidade visual, endereço e termo de garantia personalizado");

    private final String ptBrLabel;

    PlanFeature(String ptBrLabel) {
        this.ptBrLabel = ptBrLabel;
    }

    public String ptBrLabel() {
        return ptBrLabel;
    }
}
