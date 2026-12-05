package uk.goose.automations

import org.junit.Assert.*
import org.junit.Test

class RuleTest {
    private val rule = Rule("1","Test",true,listOf(Trigger.MANUAL),emptyList(),listOf(Condition(Match.EXACTLY,".")),listOf(Step(Action.LOCK)))
    @Test fun exactDotIsNotSubstring() {
        assertTrue(rule.matches(Event(Trigger.MANUAL,".")))
        for (text in listOf("", "..", " .", ". ", "hello.")) assertFalse(rule.matches(Event(Trigger.MANUAL,text)))
    }
    @Test fun disabledAndWrongTriggerNeverMatch() {
        assertFalse(rule.copy(enabled=false).matches(Event(Trigger.MANUAL,".")))
        assertFalse(rule.matches(Event(Trigger.NOTIFICATION,".")))
    }
    @Test fun smsWithoutTrustedNumbersNeverMatches() {
        assertFalse(rule.copy(triggers=listOf(Trigger.SMS)).matches(Event(Trigger.SMS,".","+447700900000")))
    }
    @Test fun multipleConditionsMustAllMatch() {
        val r=rule.copy(conditions=listOf(Condition(Match.STARTS_WITH,"a"),Condition(Match.ENDS_WITH,"z")))
        assertTrue(r.matches(Event(Trigger.MANUAL,"abz")))
        assertFalse(r.matches(Event(Trigger.MANUAL,"abc")))
    }
    @Test fun textOperators() {
        assertTrue(Condition(Match.CONTAINS,"bc").accepts("abcd"))
        assertTrue(Condition(Match.REGEX,"[0-9]+").accepts("123"))
        assertFalse(Condition(Match.REGEX,"[").accepts("123"))
    }
    @Test fun invalidZonesAreRejected() {
        assertTrue(runCatching { Zone(91.0,0.0,200f) }.isFailure)
        assertTrue(runCatching { Zone(51.5,0.0,0f) }.isFailure)
        assertTrue(runCatching { Zone(51.5,-0.1,200f) }.isSuccess)
    }
    @Test fun notificationsRequireAnExactTrustedApp() {
        val r=rule.copy(triggers=listOf(Trigger.NOTIFICATION),trustedApps=listOf("com.example.approved"))
        assertTrue(r.matches(Event(Trigger.NOTIFICATION,".","com.example.approved")))
        assertFalse(r.matches(Event(Trigger.NOTIFICATION,".","com.example.approved.fake")))
        assertFalse(r.copy(trustedApps=emptyList()).matches(Event(Trigger.NOTIFICATION,".","com.example.approved")))
    }
    @Test fun numericalConditionsAndStateFailClosed() {
        val r=rule.copy(conditions=listOf(Condition(Match.AT_MOST,"20",Subject.BATTERY_PERCENT),Condition(Match.EXACTLY,"false",Subject.CHARGING)))
        val event=Event(Trigger.MANUAL,"ignored")
        assertTrue(r.matches(event) { if(it==Subject.BATTERY_PERCENT) "19" else "false" })
        assertFalse(r.matches(event) { if(it==Subject.BATTERY_PERCENT) "21" else "false" })
        assertFalse(r.matches(event))
        assertFalse(Condition(Match.LESS_THAN,"20").accepts("NaN"))
    }
    @Test fun whatsappUsesTrustedPackageAndGenericNotificationAlias() {
        val r=rule.copy(triggers=listOf(Trigger.NOTIFICATION,Trigger.WHATSAPP_NOTIFICATION),trustedApps=listOf("com.whatsapp"))
        assertTrue(r.matches(Event(Trigger.WHATSAPP_NOTIFICATION,".","com.whatsapp")))
        assertFalse(r.matches(Event(Trigger.WHATSAPP_NOTIFICATION,".","com.whatsapp.fake")))
        assertNotNull(r.copy(trustedApps=emptyList()).validationError())
    }
    @Test fun invalidParametersAreRejected() {
        assertNotNull(rule.copy(actions=listOf(Step(Action.BRIGHTNESS,"999"))).validationError())
        assertNotNull(rule.copy(actions=listOf(Step(Action.DIAL_NUMBER))).validationError())
        assertNull(rule.copy(actions=listOf(Step(Action.BRIGHTNESS,"50"))).validationError())
    }
}
