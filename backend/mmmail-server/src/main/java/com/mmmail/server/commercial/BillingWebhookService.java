package com.mmmail.server.commercial;

import com.mmmail.server.observability.RuntimeTraceService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class BillingWebhookService {

    private final BillingProviderRegistry registry;
    private final BillingWebhookVerifier verifier;
    private final SubscriptionStateMachine stateMachine;
    private final RuntimeTraceService runtimeTraceService;
    private final String webhookSecret;
    private final BillingProviderType configuredProviderType;

    public BillingWebhookService(
            BillingProviderRegistry registry,
            BillingWebhookVerifier verifier,
            SubscriptionStateMachine stateMachine,
            RuntimeTraceService runtimeTraceService,
            @Value("${mmmail.billing.webhook.secret:}") String webhookSecret,
            @Value("${mmmail.billing.provider:none}") String billingProvider
    ) {
        this.registry = registry;
        this.verifier = verifier;
        this.stateMachine = stateMachine;
        this.runtimeTraceService = runtimeTraceService;
        this.webhookSecret = webhookSecret;
        this.configuredProviderType = BillingProviderType.fromWireValue(billingProvider);
    }

    public BillingWebhookApplyResult process(BillingWebhookEvent event, String signatureHeader) {
        return runtimeTraceService.observe("mmmail.billing.webhook", Map.of(
                "component", "billing",
                "provider", configuredProviderType.wireValue(),
                "status", event.status().name()
        ), () -> {
            verifier.verify(event, signatureHeader, webhookSecret);
            BillingProvider provider = registry.require(configuredProviderType);
            if (configuredProviderType != BillingProviderType.WEBHOOK || !provider.supportsPaidState()) {
                throw new IllegalStateException("Configured billing provider cannot apply paid state");
            }
            return stateMachine.apply(event);
        });
    }
}
