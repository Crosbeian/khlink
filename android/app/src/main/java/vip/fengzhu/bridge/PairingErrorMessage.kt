package vip.fengzhu.bridge

object PairingErrorMessage {
    /** Where a phone user opens or renews khLink membership (the website member center). */
    const val MEMBERSHIP_URL = "https://khsci.com/khlink/account#membership"

    /** Failures a membership fixes: the screen then offers a way to open one. */
    fun needsMembership(message: String): Boolean = message.startsWith("Free data used up.") || message.contains("免费流量已用完")

    /** Account login does not use a pairing QR; keep its failures distinct. */
    fun fromAccountLogin(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("active khLink membership is required for phone login", ignoreCase = true) ->
                "Free data used up. Phone sign-in resumes on the first of next month. Direct QR pairing does not count towards this limit."
            message.contains("not allowed to use phone login", ignoreCase = true) ->
                "Phone sign-in is unavailable for this account. Contact your administrator."
            message.contains("khLink account is disabled", ignoreCase = true) ->
                "This khLink account is disabled. Contact support."
            message.contains("already has ten phones", ignoreCase = true) ->
                "This account has 10 linked phones. Remove an unused phone in Devices."
            message.contains("Unable to resolve host", ignoreCase = true) ||
                message.contains("Failed to connect", ignoreCase = true) ||
                message.contains("timeout", ignoreCase = true) -> "Could not connect. Check the network and try again."
            message.trimStart().startsWith("4") -> "Sign-in failed. Check your account and try again."
            message.trimStart().startsWith("5") -> "Sign-in service unavailable. Try again later."
            message.isNotBlank() -> message
            else -> "Sign-in failed. Try again."
        }
    }

    fun from(error: Throwable, imageSource: Boolean = false): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("Pairing code not found", ignoreCase = true) ||
                message.contains("Pairing code expired", ignoreCase = true) ||
                message.contains("Pairing code has expired", ignoreCase = true) ||
                message.contains("Invalid pairing secret", ignoreCase = true) ||
                message.contains("配对二维码已过期") -> "Invalid or expired QR code. Generate a new one on the PC."
            message.contains("Pairing was already consumed", ignoreCase = true) ->
                "This QR code has already been used. Generate a new one on the PC."
            message.contains("Unable to resolve host", ignoreCase = true) ||
                message.contains("Failed to connect", ignoreCase = true) ||
                message.contains("timeout", ignoreCase = true) -> "Could not connect. Check the network and try again."
            message.isNotBlank() && !message.trimStart().startsWith("4") &&
                !message.trimStart().startsWith("5") -> message
            message.trimStart().startsWith("4") -> "Invalid or expired QR code. Generate a new one on the PC."
            message.trimStart().startsWith("5") -> "Pairing unavailable. Try again later."
            imageSource -> "Choose an image showing the entire QR code from your PC."
            else -> "Could not pair. Generate a new QR code on the PC."
        }
    }
}
