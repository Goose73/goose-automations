package uk.goose.automations

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test fun branchesAndVariables() {
        val steps=listOf(Step(Action.SET_VARIABLE,"count=2"),Step(Action.ADD_NUMBER,"count=3"),Step(Action.IF,"VAR:count|AT_LEAST|5"),Step(Action.NOTIFY,"yes"),Step(Action.ELSE),Step(Action.LOCK),Step(Action.END_IF))
        val logic=Logic(steps,Event(Trigger.MANUAL)) { null }
        val actual=generateSequence { logic.next() }.mapNotNull { it.step }.toList()
        assertEquals(listOf(Step(Action.NOTIFY,"yes")),actual)
    }
    @Test fun invalidBranchesAndDelay() {
        assertNotNull(Logic.error(listOf(Step(Action.ELSE))))
        assertNotNull(Logic.error(listOf(Step(Action.IF,"EVENT_TEXT|EXACTLY|x"))))
        assertNotNull(Logic.error(listOf(Step(Action.WAIT,"31"))))
        assertNotNull(Logic.error(List(3) { Step(Action.WAIT,"30") }))
    }
    @Test fun previewOnlyDescribesActions() {
        val logic=Logic(listOf(Step(Action.WAIT,"2"),Step(Action.LOCK)),Event(Trigger.MANUAL)) { null }
        assertEquals(listOf("WAIT 2s","Run LOCK"),logic.preview())
    }
}
