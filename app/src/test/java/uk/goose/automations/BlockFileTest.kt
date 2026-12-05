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
}
