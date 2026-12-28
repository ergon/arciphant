package ch.ergon.arciphant.example.billing.application;

import ch.ergon.arciphant.example.orders.api.OrderId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InvoiceServiceTest {

    @Test
    void invoiceNumberContainsOrderId() {
        assertEquals("invoice-order-1", new InvoiceService().invoiceNumber(new OrderId("order-1")));
    }
}
