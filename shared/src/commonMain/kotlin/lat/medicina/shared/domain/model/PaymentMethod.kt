package lat.medicina.shared.domain.model

/**
 * How the holder settles the certificate fee.
 *
 * Only [PAGO_MOVIL] is offered for now: it is the transfer method that matches the local
 * "pago móvil" habit and it needs nothing more from the holder than the reference they type
 * after paying. [ZELLE] is declared so the UI can grow without changing the state shape.
 */
enum class PaymentMethod(val labelEs: String) {
    PAGO_MOVIL("Pago Móvil"),
    ZELLE("Zelle"),
    ;

    /** True when the method needs a reference typed by the holder after paying. */
    val requiresReference: Boolean get() = this != ZELLE
}
