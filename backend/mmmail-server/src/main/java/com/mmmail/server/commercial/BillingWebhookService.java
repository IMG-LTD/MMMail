package com.mmmail.server.commercial;

import com.mmmail.server.observability.RuntimeTraceService;
import com.mmmail.server.service.AuditService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class BillingWebhookService {

    private final BillingProviderRegistry registry;
    private final BillingWebhookVerifier verifier;
    private final SubscriptionStateMachine stateMachine;
    private final RuntimeTraceService runtimeTraceService;
    private final AuditService auditService;
    private final String webhookSecret;
    private final BillingProviderType configuredProviderType;

    public BillingWebhookService(
            BillingProviderRegistry registry,
            BillingWebhookVerifier verifier,
            SubscriptionStateMachine stateMachine,
            RuntimeTraceService runtimeTraceService,
            @Value("${mmmail.billing.webhook.secret:}") String webhookSecret,
            @Value("${mmmail.billing.provider:none}") String billingProvider,
            AuditService auditService
    ) {
        this.registry = registry;
        this.verifier = verifier;
        this.stateMachine = stateMachine;
        this.runtimeTraceService = runtimeTraceService;
        this.auditService = auditService;
        this.webhookSecret = webhookSecret;
        this.configuredProviderType = BillingProviderType.fromWireValue(billingProvider);
    }

    public BillingWebhookApplyResult process(BillingWebhookEvent event, String signatureHeader) {
        try {
            return runtimeTraceService.observe("mmmail.billing.webhook", traceTags(event), () -> apply(event, signatureHeader));
        } catch (BillingWebhookVerificationException ex) {
            recordAudit(event, "rejected", ex.reason().name());
            throw ex;
        } catch (BillingWebhookProcessingException ex) {
            recordAudit(event, "rejected", ex.reason().name());
            throw ex;
        }
    }

    private BillingWebhookApplyResult apply(BillingWebhookEvent event, String signatureHeader) {
        verifier.verify(event, signatureHeader, webhookSecret);
        BillingProvider provider = registry.require(configuredProviderType);
        if (configuredProviderType != BillingProviderType.WEBHOOK || !provider.supportsPaidState()) {
            throw new BillingWebhookProcessingException(BillingWebhookProcessingFailureReason.PROVIDER_UNSUPPORTED);
        }
        BillingWebhookApplyResult result = stateMachine.apply(event);
        recordAudit(event, result.name().toLowerCase(), null);
        return result;
    }

    private Map<String, String> traceTags(BillingWebhookEvent event) {
        return Map.of(
                "component", "billing",
                "provider", configuredProviderType.wireValue(),
                "status", event.status().name()
        );
    }

    private void recordAudit(BillingWebhookEvent event, String result, String reason) {
        String detail = auditDetail(event, result, reason);
        auditService.record(null, "billing.webhook.action", detail, "0.0.0.0", event.orgId());
    }

    private String auditDetail(BillingWebhookEvent event, String result, String reason) {
        String detail = "orgId=%s,eventId=%s,provider=%s,status=%s,result=%s"
                .formatted(event.orgId(), event.eventId(), configuredProviderType.wireValue(), event.status(), result);
        return reason == null ? detail : detail + ",reason=" + reason;
    }
}
