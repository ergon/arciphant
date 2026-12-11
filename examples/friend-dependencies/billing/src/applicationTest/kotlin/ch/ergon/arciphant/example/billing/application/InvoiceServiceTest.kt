package ch.ergon.arciphant.example.billing.application

import ch.ergon.arciphant.example.billing.domain.Invoice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class InvoiceServiceTest {

    @Test
    fun `it should create invoice`() {
        assertEquals(42, InvoiceService().create(42).amount)
    }

    @Test
    fun `it should see the internals of the friend component`() {
        // the test source set of 'application' sees the internals of 'domain' as well
        assertEquals(1, Invoice.unvalidated(1).amount)
    }
}
