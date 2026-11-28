package com.benchos.api.billing.internal.service;

import com.benchos.api.billing.PlanCode;
import com.benchos.api.billing.internal.config.BillingProperties;
import com.benchos.api.billing.internal.repository.TenantSubscriptionRepository;
import com.benchos.api.shared.mail.EmailMessage;
import com.benchos.api.shared.mail.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class BillingEmailService {

    private static final Logger log = LoggerFactory.getLogger(BillingEmailService.class);

    private final EmailSender emailSender;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final BillingProperties billingProperties;

    public BillingEmailService(
            EmailSender emailSender,
            TenantSubscriptionRepository subscriptionRepository,
            BillingProperties billingProperties
    ) {
        this.emailSender = emailSender;
        this.subscriptionRepository = subscriptionRepository;
        this.billingProperties = billingProperties;
    }

    public void sendTrialEndingSoonEmail(UUID tenantId, int daysRemaining) {
        Optional<TenantSubscriptionRepository.TenantBillingProfileProjection> profileOpt =
                subscriptionRepository.findBillingProfileByTenantId(tenantId);
        if (profileOpt.isEmpty() || profileOpt.get().getOwnerEmail() == null) {
            return;
        }
        var profile = profileOpt.get();
        String billingUrl = billingProperties.getWebAppUrl() + "/settings?tab=billing";
        String daysText = daysRemaining <= 1 ? "termina hoje" : "termina em " + daysRemaining + " dias";

        String subject = "BenchOS · Seu teste grátis " + daysText;
        String html = """
                <div style="font-family:Inter,Arial,sans-serif;max-width:560px;margin:0 auto;color:#0f172a;line-height:1.6;">
                  <h2 style="margin-bottom:8px;">Olá, %s!</h2>
                  <p>O período de teste grátis da oficina <strong>%s</strong> no BenchOS %s.</p>
                  <p>Para continuar abrindo OS, enviando orçamentos no WhatsApp e controlando seu caixa sem interrupção, escolha o plano <strong>Solo (R$ 39/mês)</strong> ou <strong>Equipe (R$ 59/mês)</strong> no Painel Web.</p>
                  <p style="margin:24px 0;">
                    <a href="%s" style="background:#2563eb;color:#ffffff;padding:12px 20px;border-radius:10px;text-decoration:none;font-weight:600;display:inline-block;">Escolher meu plano</a>
                  </p>
                  <p style="font-size:12px;color:#64748b;">Seus dados nunca são apagados caso o teste expire — eles permanecem seguros em modo somente leitura até a regularização.</p>
                </div>
                """.formatted(
                escapeHtml(profile.getOwnerName()),
                escapeHtml(profile.getShopName()),
                daysText,
                billingUrl
        );
        String text = "Olá, " + profile.getOwnerName() + "!\n\n"
                + "O período de teste grátis da oficina " + profile.getShopName() + " no BenchOS " + daysText + ".\n"
                + "Escolha o plano Solo (R$ 39/mês) ou Equipe (R$ 59/mês) no Painel Web:\n"
                + billingUrl + "\n\n"
                + "Seus dados nunca são apagados caso o teste expire.";

        sendSafely(profile.getOwnerEmail(), subject, html, text, "trial-ending", tenantId);
    }

    public void sendSubscriptionActivatedEmail(UUID tenantId, PlanCode planCode) {
        Optional<TenantSubscriptionRepository.TenantBillingProfileProjection> profileOpt =
                subscriptionRepository.findBillingProfileByTenantId(tenantId);
        if (profileOpt.isEmpty() || profileOpt.get().getOwnerEmail() == null) {
            return;
        }
        var profile = profileOpt.get();
        String billingUrl = billingProperties.getWebAppUrl() + "/settings?tab=billing";
        String planLabel = planCode == PlanCode.TEAM ? "Equipe (R$ 59/mês)" : "Solo (R$ 39/mês)";

        String subject = "BenchOS · Assinatura " + planLabel + " confirmada!";
        String html = """
                <div style="font-family:Inter,Arial,sans-serif;max-width:560px;margin:0 auto;color:#0f172a;line-height:1.6;">
                  <h2 style="margin-bottom:8px;">Assinatura confirmada! 🎉</h2>
                  <p>Olá, %s! O pagamento da oficina <strong>%s</strong> foi confirmado e o plano <strong>BenchOS %s</strong> está ativo.</p>
                  <p>Você pode acompanhar suas faturas, trocar de plano ou gerenciar sua assinatura a qualquer momento pelo Painel Web:</p>
                  <p style="margin:24px 0;">
                    <a href="%s" style="background:#2563eb;color:#ffffff;padding:12px 20px;border-radius:10px;text-decoration:none;font-weight:600;display:inline-block;">Acessar minha assinatura</a>
                  </p>
                  <p style="font-size:12px;color:#64748b;">Obrigado por confiar no BenchOS na rotina da sua bancada!</p>
                </div>
                """.formatted(
                escapeHtml(profile.getOwnerName()),
                escapeHtml(profile.getShopName()),
                planLabel,
                billingUrl
        );
        String text = "Assinatura confirmada!\n\n"
                + "Olá, " + profile.getOwnerName() + "! O plano BenchOS " + planLabel
                + " da oficina " + profile.getShopName() + " está ativo.\n"
                + "Gerencie suas faturas em: " + billingUrl;

        sendSafely(profile.getOwnerEmail(), subject, html, text, "subscription-activated", tenantId);
    }

    public void sendPaymentOverdueEmail(UUID tenantId, String invoiceUrl, int gracePeriodDays) {
        Optional<TenantSubscriptionRepository.TenantBillingProfileProjection> profileOpt =
                subscriptionRepository.findBillingProfileByTenantId(tenantId);
        if (profileOpt.isEmpty() || profileOpt.get().getOwnerEmail() == null) {
            return;
        }
        var profile = profileOpt.get();
        String targetUrl = (invoiceUrl != null && !invoiceUrl.isBlank())
                ? invoiceUrl
                : billingProperties.getWebAppUrl() + "/settings?tab=billing";

        String subject = "BenchOS · Fatura em aberto da oficina " + profile.getShopName();
        String html = """
                <div style="font-family:Inter,Arial,sans-serif;max-width:560px;margin:0 auto;color:#0f172a;line-height:1.6;">
                  <h2 style="margin-bottom:8px;">Fatura em aberto</h2>
                  <p>Olá, %s. Identificamos que a fatura mensal da oficina <strong>%s</strong> ainda está pendente.</p>
                  <p>Você possui um período de carência de <strong>%d dias</strong> com acesso normal antes de entrar em modo somente leitura. Regularize facilmente via Pix, Cartão ou Boleto:</p>
                  <p style="margin:24px 0;">
                    <a href="%s" style="background:#d97706;color:#ffffff;padding:12px 20px;border-radius:10px;text-decoration:none;font-weight:600;display:inline-block;">Abrir fatura para pagamento</a>
                  </p>
                  <p style="font-size:12px;color:#64748b;">Caso já tenha efetuado o pagamento, desconsidere este aviso — a compensação é automática.</p>
                </div>
                """.formatted(
                escapeHtml(profile.getOwnerName()),
                escapeHtml(profile.getShopName()),
                gracePeriodDays,
                targetUrl
        );
        String text = "Fatura em aberto — BenchOS\n\n"
                + "Olá, " + profile.getOwnerName() + ". A fatura da oficina " + profile.getShopName() + " está pendente.\n"
                + "Regularize em até " + gracePeriodDays + " dias para manter o acesso completo:\n"
                + targetUrl;

        sendSafely(profile.getOwnerEmail(), subject, html, text, "payment-overdue", tenantId);
    }

    private void sendSafely(
            String to,
            String subject,
            String html,
            String text,
            String kind,
            UUID tenantId
    ) {
        try {
            emailSender.send(new EmailMessage(to, subject, html, text));
        } catch (Exception ex) {
            log.warn("Failed sending billing email ({}) for tenant={}: {}", kind, tenantId, ex.getMessage());
        }
    }

    private static String escapeHtml(String value) {
        if (value == null) return "";
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
