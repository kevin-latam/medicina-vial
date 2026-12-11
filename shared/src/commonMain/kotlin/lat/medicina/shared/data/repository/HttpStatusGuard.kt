package lat.medicina.shared.data.repository

private const val HTTP_BAD_REQUEST = 400
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_FORBIDDEN = 403
private const val HTTP_NOT_FOUND = 404
private const val HTTP_CONFLICT = 409
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val HTTP_NOT_IMPLEMENTED = 501

internal fun requireHttpSuccess(
    isSuccess: Boolean,
    statusCode: Int,
    fallbackMessage: String,
) {
    if (isSuccess) return
    val reason = when (statusCode) {
        HTTP_BAD_REQUEST -> "Verifica los datos ingresados e intenta nuevamente."
        HTTP_UNAUTHORIZED -> "Tu sesión expiró. Vuelve a iniciar sesión."
        HTTP_FORBIDDEN -> "No tienes permiso para realizar esta acción."
        HTTP_NOT_FOUND -> "No se encontró el registro solicitado."
        HTTP_CONFLICT -> "La operación no puede completarse en el estado actual."
        HTTP_TOO_MANY_REQUESTS -> "Demasiados intentos. Espera unos segundos e intenta de nuevo."
        HTTP_NOT_IMPLEMENTED -> "El procesador de pagos no está habilitado en este entorno."
        else -> fallbackMessage
    }
    error("$reason ($statusCode)")
}
