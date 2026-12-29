package vip.fengzhu.bridge

import org.junit.Assert.assertEquals
import org.junit.Test

class PairingErrorMessageTest {
    @Test
    fun membershipFailuresOfferTheMemberCenter() {
        val noMembership = PairingErrorMessage.fromAccountLogin(IllegalStateException("403: {\"message\":\"An active khLink membership is required for phone login\"}"))
        org.junit.Assert.assertTrue(PairingErrorMessage.needsMembership(noMembership))
        org.junit.Assert.assertTrue(PairingErrorMessage.needsMembership("本月免费流量已用完，远程操作暂停到下月 1 日。扫码直连不计流量，可以改用直连"))
        org.junit.Assert.assertFalse(PairingErrorMessage.needsMembership("Invalid or expired QR code. Generate a new one on the PC."))
        assertEquals("https://khsci.com/khlink/account#membership", PairingErrorMessage.MEMBERSHIP_URL)
    }

    @Test
    fun distinguishesAccountLoginFailuresFromQrPairingFailures() {
        assertEquals(
            "Free data used up. Phone sign-in resumes on the first of next month. Direct QR pairing does not count towards this limit.",
            PairingErrorMessage.fromAccountLogin(IllegalStateException("403: {\"message\":\"An active khLink membership is required for phone login\"}")),
        )
        assertEquals(
            "Phone sign-in is unavailable for this account. Contact your administrator.",
            PairingErrorMessage.fromAccountLogin(IllegalStateException("403: {\"message\":\"This khLink account is not allowed to use phone login\"}")),
        )
        assertEquals(
            "This khLink account is disabled. Contact support.",
            PairingErrorMessage.fromAccountLogin(IllegalStateException("400: {\"message\":\"This khLink account is disabled\"}")),
        )
        assertEquals(
            "Sign-in failed. Check your account and try again.",
            PairingErrorMessage.fromAccountLogin(IllegalStateException("400: invalid request")),
        )
        assertEquals(
            "Could not connect. Check the network and try again.",
            PairingErrorMessage.fromAccountLogin(IllegalStateException("Failed to connect")),
        )
    }

    @Test
    fun mapsMissingAndExpiredPairingCodes() {
        val expected = "Invalid or expired QR code. Generate a new one on the PC."
        assertEquals(expected, PairingErrorMessage.from(IllegalStateException("400: {\"message\":\"Pairing code not found\"}")))
        assertEquals(expected, PairingErrorMessage.from(IllegalStateException("配对二维码已过期，请在电脑端重新生成")))
    }

    @Test
    fun keepsFriendlyLocalValidationMessages() {
        assertEquals(
            "图片中没有识别到 KH Link 二维码",
            PairingErrorMessage.from(IllegalArgumentException("图片中没有识别到 KH Link 二维码"), imageSource = true),
        )
    }

    @Test
    fun hidesUnknownServerResponses() {
        assertEquals(
            "Pairing unavailable. Try again later.",
            PairingErrorMessage.from(IllegalStateException("500: internal server error")),
        )
        assertEquals(
            "Invalid or expired QR code. Generate a new one on the PC.",
            PairingErrorMessage.from(IllegalStateException("400: invalid request"), imageSource = true),
        )
    }
}
