package uk.goose.automations

/** A bounded, declarative interpreter. No scripting runtime, networking or arbitrary commands. */
class Logic(private val steps: List<Step>, private val event: Event, private val state: (Subject)->String?) {
    private val variables=mutableMapOf<String,String>()
    private val branches=mutableListOf<Boolean>()
    private var index=0
    data class Output(val step: Step?=null,val delayMs: Long=0,val description: String)
    companion object {
        private val name=Regex("[A-Za-z][A-Za-z0-9_]{0,31}")
        val kinds=setOf(Action.IF,Action.ELSE,Action.END_IF,Action.WAIT,Action.SET_VARIABLE,Action.ADD_NUMBER)
        fun error(steps: List<Step>): String? {
            val stack=mutableListOf<Boolean>(); var delay=0L
            if(steps.size>200) return "Maximum 200 blocks per automation"
            for(s in steps) when(s.kind) {
                Action.IF -> { val p=s.value.split('|',limit=3); if(p.size!=3 || (p[0].removePrefix("VAR:").let { if(p[0].startsWith("VAR:")) !name.matches(it) else runCatching { Subject.valueOf(it) }.isFailure }) || runCatching { Match.valueOf(p[1]) }.isFailure) return "IF needs subject|comparison|value"; stack.add(false); if(stack.size>8) return "Maximum eight nested IF blocks" }
                Action.ELSE -> { if(stack.isEmpty() || stack.last()) return "ELSE needs an unmatched IF"; stack[stack.lastIndex]=true }
                Action.END_IF -> { if(stack.isEmpty()) return "END IF needs an IF"; stack.removeAt(stack.lastIndex) }
                Action.WAIT -> { val n=s.value.toLongOrNull() ?: return "WAIT needs seconds"; if(n !in 0..30) return "WAIT must be 0–30 seconds"; delay+=n; if(delay>60) return "Maximum 60 seconds of waits per run" }
                Action.SET_VARIABLE,Action.ADD_NUMBER -> { val p=s.value.split('=',limit=2); if(p.size!=2 || !name.matches(p[0]) || p[1].length>1024 || (s.kind==Action.ADD_NUMBER && p[1].toDoubleOrNull()?.isFinite()!=true)) return "Use name=value for variables" }
                else -> Unit
            }
            return if(stack.isEmpty()) null else "Close all IF blocks with END IF"
        }
    }
    init { require(error(steps)==null) { error(steps) ?: "Invalid logic" } }
    fun next(): Output? {
        while(index<steps.size) {
            val s=steps[index++]
            val active=branches.all { it }
            when(s.kind) {
                Action.IF -> {
                    val p=s.value.split('|',limit=3)
                    val actual=if(!active) null else if(p[0].startsWith("VAR:")) variables[p[0].removePrefix("VAR:")] else when(val subject=Subject.valueOf(p[0])) { Subject.EVENT_TEXT -> event.text; Subject.EVENT_SOURCE -> event.source; else -> state(subject) }
                    val matched=actual!=null && Condition(Match.valueOf(p[1]),p[2]).accepts(actual)
                    branches.add(matched)
                    return Output(description="IF: ${if(!active) "skipped" else if(matched) "true" else "false"}")
                }
                Action.ELSE -> { branches[branches.lastIndex]=!branches.last(); return Output(description="ELSE: ${if(branches.all { it }) "active" else "skipped"}") }
                Action.END_IF -> { branches.removeAt(branches.lastIndex); return Output(description="END IF") }
                else -> if(!active) return Output(description="Skipped ${s.kind.name}")
            }
            when(s.kind) {
                Action.WAIT -> return Output(delayMs=s.value.toLong()*1000,description="WAIT ${s.value}s")
                Action.SET_VARIABLE -> { val p=s.value.split('=',limit=2); variables[p[0]]=p[1]; return Output(description="Set variable ${p[0]}") }
                Action.ADD_NUMBER -> { val p=s.value.split('=',limit=2); val n=(variables[p[0]]?.toDoubleOrNull() ?: 0.0)+p[1].toDouble(); require(n.isFinite()) { "Calculation out of range" }; variables[p[0]]=n.toString(); return Output(description="Calculated ${p[0]}") }
                else -> return Output(step=s,description="Run ${s.kind.name}")
            }
        }
        return null
    }
    fun preview(): List<String> = buildList { while(true) { val output=next() ?: break; add(output.description) } }
}
