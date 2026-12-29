package vip.fengzhu.bridge

import org.junit.Assert.assertEquals
import org.junit.Test

class SkyMessagesTest {
    @Test fun legacyConnectorErrorsAreEnglishAtTheUiBoundary() {
        assertEquals("Voice disconnected.", skyDisplayMessage("语音已断开"))
        assertEquals("The screen changed. No action taken.", skyDisplayMessage("画面已过期，未执行操作"))
        assertEquals("The PC denied access, locked or stopped sharing.", skyDisplayMessage("电脑未授权、已锁屏或共享已结束"))
    }

    @Test fun unknownAndAlreadyTranslatedTextIsNeverRewritten() {
        for (text in listOf("", "Voice disconnected.", "未识别 · 17", "debug: 语音已断开")) {
            assertEquals(text, skyDisplayMessage(text))
        }
    }
}
