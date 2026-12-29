package vip.fengzhu.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnboardingStateTest {
    @Test
    fun aFreshInstallIsDecidedAtLegalConsent() {
        assertNull(OnboardingState.resolve(stored = null, consentedBefore = false))
    }

    @Test
    fun anInstallThatConsentedBeforeTheGuideExistedNeverSeesIt() {
        assertEquals(OnboardingState.Done, OnboardingState.resolve(stored = null, consentedBefore = true))
    }

    @Test
    fun aPendingGuideSurvivesARestartUntilFinished() {
        assertEquals(OnboardingState.Pending, OnboardingState.resolve(stored = "pending", consentedBefore = true))
        assertEquals(OnboardingState.Done, OnboardingState.resolve(stored = "done", consentedBefore = false))
        assertEquals(OnboardingState.Done, OnboardingState.resolve(stored = "garbage", consentedBefore = false))
    }

    @Test
    fun stepsRunInOrder() {
        assertEquals(listOf("Choose a theme", "Agents", "Alerts and battery", "Ready"), OnboardingStep.entries.map { it.title })
        assertEquals(OnboardingStep.Agents, OnboardingStep.Theme.next)
        assertNull(OnboardingStep.Finish.next)
        assertNull(OnboardingStep.Theme.previous)
    }
}
