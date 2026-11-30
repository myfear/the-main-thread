package com.themainthread.invoice;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class InvoiceService {

    private final FraudScorePort fraudScorePort;
    private final InvoiceRiskCalculator calculator = new InvoiceRiskCalculator();

    public InvoiceService(FraudScorePort fraudScorePort) {
        this.fraudScorePort = fraudScorePort;
    }

    @Transactional
    public InvoiceResponse create(InvoiceDraft draft) {
        String vendor = draft.vendor().trim();
        Risk risk = calculator.assess(draft, fraudScorePort.score(vendor));

        InvoiceEntity invoice = new InvoiceEntity();
        invoice.vendor = vendor;
        invoice.amount = draft.amount();
        invoice.risk = risk;
        invoice.persist();

        return new InvoiceResponse(invoice.id, vendor, draft.amount(), risk);
    }
}
