package uk.goose.automations

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Declarative data only; imported files never execute code or grant permissions. */
object BlockFile {
    const val FORMAT = "goose.automations.blocks"
    const val VERSION = 1
    const val LIBRARY_URL = "https://github.com/Goose73/goose-automations/tree/main/block-library"
    fun export(rules: List<Rule>): String = JSONObject().put("format", FORMAT).put("version", VERSION)
        .put("automations", JSONArray(rules.map { it.copy(enabled=false,trusted=emptyList(),trustedApps=emptyList(),actions=it.actions.map { step -> step.copy(recipient="") }).json() })).toString(2)

    fun parse(text: String): List<Rule> {
        require(text.length <= 2_000_000) { "File too large" }
        val trimmed=text.trim()
        val array=if(trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed).let {
            require(it.getString("format")==FORMAT && it.getInt("version")==VERSION) { "Unsupported block format" }
            it.getJSONArray("automations")
        }
        return array.objects().map { raw ->
            // Trust, activation and identity can only be assigned locally after import.
            val copy=JSONObject(raw.toString()).put("id",UUID.randomUUID().toString()).put("enabled",false)
                .put("trusted",JSONArray()).put("trustedApps",JSONArray())
            val parsed=Rule.from(copy)
            val r=parsed.copy(actions=parsed.actions.map { it.copy(recipient="") })
            require(r.name.isNotBlank() && r.triggers.isNotEmpty() && r.actions.isNotEmpty()) { "Incomplete automation" }
            require(Logic.error(r.actions)==null) { Logic.error(r.actions) ?: "Invalid logic" }
            require(Trigger.LOCATION !in r.triggers || r.zone!=null) { "Location block needs a zone" }
            require(r.actions.all { it.kind !in setOf(Action.HOME,Action.BACK,Action.RECENTS) || r.triggers.none { t -> t in externalTriggers } }) { "Navigation requires local triggers" }
            r
        }
    }
}
