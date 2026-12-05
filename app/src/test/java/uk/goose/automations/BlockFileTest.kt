package uk.goose.automations

import org.junit.Assert.*
import org.junit.Test

class BlockFileTest {
    @Test fun importedRuleIsEditableAndUntrusted() {
        val text="""{"format":"goose.automations.blocks","version":1,"automations":[{"name":"Lock","enabled":true,"trusted":["+447700900000"],"triggers":["SMS"],"conditions":[{"kind":"EXACTLY","value":"."}],"actions":[{"kind":"LOCK","value":""}]}]}"""
        val rule=BlockFile.parse(text).single()
        assertFalse(rule.enabled)
        assertTrue(rule.trusted.isEmpty())
        assertEquals(Trigger.SMS,rule.triggers.single())
        assertEquals(Condition(Match.EXACTLY,"."),rule.conditions.single())
        assertEquals(Action.LOCK,rule.actions.single().kind)
        assertFalse(BlockFile.parse(BlockFile.export(listOf(rule))).single().enabled)
    }
    @Test fun unknownVersionRejected() {
        assertTrue(runCatching { BlockFile.parse("""{"format":"goose.automations.blocks","version":99,"automations":[]}""") }.isFailure)
    }
    @Test fun importedRecipientsAndTrustAreRemoved() {
        val data="""{"format":"goose.automations.blocks","version":1,"automations":[{"name":"Draft","triggers":["MANUAL"],"conditions":[{"kind":"AT_MOST","value":"20","subject":"BATTERY_PERCENT"}],"actions":[{"kind":"DRAFT_SMS","value":"Hello","recipient":"+447700900000"}]}]}"""
        val rule=BlockFile.parse(data).single()
        assertEquals(Subject.BATTERY_PERCENT,rule.conditions.single().subject)
        assertEquals("",rule.actions.single().recipient)
        assertFalse(rule.enabled)
    }
}
