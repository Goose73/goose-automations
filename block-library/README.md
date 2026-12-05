# Goose Automations block library (v1)

Use this specification to create a `.goose.json` file that Goose Automations can import into its visual WHEN / IF / THEN editor. The format is declarative JSON, not executable Kotlin, JavaScript or shell code. All imported automations start disabled and trusted sources must be selected on the phone.

## File format

```json
{
  "format": "goose.automations.blocks",
  "version": 1,
  "automations": [
    {
      "name": "Lock by SMS",
      "triggers": ["SMS"],
      "conditions": [{"kind": "EXACTLY", "value": "."}],
      "actions": [{"kind": "LOCK", "value": ""}],
      "enabled": false,
      "trusted": [],
      "trustedApps": [],
      "zone": null
    }
  ]
}
```

### WHEN blocks

| ID | Event text / parameter |
|---|---|
| SMS | Message body; approved sender number required locally |
| NOTIFICATION | Notification text; approved package required locally |
| CHARGING | Empty |
| UNPLUGGED | Empty |
| MANUAL | Explicit manual action test |
| BATTERY | Percentage, e.g. `20` |
| WIFI | `CONNECTED` or `DISCONNECTED` |
| BLUETOOTH | `CONNECTED` or `DISCONNECTED` followed by device name |
| TIME | Local `HH:mm` minute event; no alarm |
| APP_OPENED | Exact app package name |
| LOCATION | `ENTERED` or `EXITED`; zone required |

At least one WHEN block is required. Multiple triggers are OR alternatives.

### IF blocks

Each condition has `kind` and a string `value`. All conditions must match the event text. Empty conditions mean no text filter.

| ID | Meaning |
|---|---|
| EXACTLY | Case-sensitive whole text equals value |
| CONTAINS | Contains value |
| STARTS_WITH | Starts with value |
| ENDS_WITH | Ends with value |
| REGEX | Entire text matches a Kotlin regex |

### THEN blocks

Actions run in listed order; each has `kind` and a string `value`.

| ID | Value |
|---|---|
| LOCK | Empty; requires device-admin force-lock permission |
| NOTIFY | Notification message |
| VOLUME | Integer 0–100 (media volume) |
| PLAY_PAUSE | Empty |
| LAUNCH_APP | Android package name; background launches show a notification |
| BRIGHTNESS | Integer 0–100; requires system settings permission |
| HOME | Empty; local triggers only |
| BACK | Empty; local triggers only |
| RECENTS | Empty; local triggers only |

For LOCATION, set `zone` to an object containing `latitude` (-90…90), `longitude` (-180…180), and `radius` (100–100000 metres). Otherwise set `zone` to null.

## AI prompt

Read this block library and generate a valid `.goose.json` file for my described automation. Use only listed block IDs and parameters. Do not generate executable code, invent permissions or add trusted senders. Leave all rules disabled. If something is unsupported, explain the limitation instead. Return the file for importing and editing in Goose Automations.
