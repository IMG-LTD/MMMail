package com.mmmail.server.commercial;

public class BillingWebhookProcessingException extends RuntimeException {

    private final BillingWebhookProcessingFailureReason reason;

    public BillingWebhookProcessingException(BillingWebhookProcessingFailureReason reason) {
        super("Billing webhook processing failed: " + reason);
        this.reason = reason;
    }

    public BillingWebhookProcessingFailureReason reason() {
        return reason;
    }
}
