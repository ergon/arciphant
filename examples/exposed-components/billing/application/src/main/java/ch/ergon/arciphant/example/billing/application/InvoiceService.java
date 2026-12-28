package ch.ergon.arciphant.example.billing.application;

import ch.ergon.arciphant.example.orders.api.OrderId;

public class InvoiceService {

    public String invoiceNumber(OrderId orderId) {
        return "invoice-" + orderId.value();
    }
}
