package ch.ergon.arciphant.example.billing.application

import ch.ergon.arciphant.example.billing.domain.Invoice

class InvoiceService {

    fun create(amount: Long): Invoice {
        require(amount > 0) { "amount must be positive" }
        // accesses the internal API of the 'domain' component, which is declared as friend dependency
        return Invoice.unvalidated(amount)
    }
}
