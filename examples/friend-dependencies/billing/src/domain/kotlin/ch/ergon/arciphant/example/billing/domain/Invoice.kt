package ch.ergon.arciphant.example.billing.domain

class Invoice internal constructor(val amount: Long) {

    internal companion object {
        internal fun unvalidated(amount: Long) = Invoice(amount)
    }
}
