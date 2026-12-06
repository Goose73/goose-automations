# Goose Automations block library (v1)

Use this specification to create a `.goose.json` file that Goose Automations can import into its visual WHEN / IF / THEN editor. The format is declarative JSON, not executable Kotlin, JavaScript or shell code. All imported automations start disabled and trusted sources must be selected on the phone.

Blocks are grouped into Messages, Security, Battery, Connections, Sound & media, Display, Settings, Apps, Navigation, Location and General. See [schema.json](schema.json) for the machine-readable format.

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
| WHATSAPP_NOTIFICATION | WhatsApp or WhatsApp Business notification text; approved package required locally. This is a notification event, not authenticated access to a WhatsApp chat. |
| CHARGING | Empty |
| UNPLUGGED | Empty |
| MANUAL | Explicit manual action test |
| BATTERY | Percentage, e.g. `20` |
| BATTERY_LOW | Empty; Android's low battery warning |
| BATTERY_OKAY | Empty; battery recovered after low warning |
| POWER_SAVE | `ON` or `OFF` |
| WIFI | `CONNECTED` or `DISCONNECTED` |
| BLUETOOTH | `CONNECTED` or `DISCONNECTED` followed by device name |
| NETWORK | `CONNECTED` or `DISCONNECTED` for the default network with Internet capability; does not contact a server |
| AIRPLANE_MODE | `ON` or `OFF` |
| SCREEN_ON | Empty; Android screen interactive event |
| SCREEN_OFF | Empty; Android screen non-interactive event |
| DEVICE_UNLOCKED | Empty; Android user-present event |
| TIME | Local `HH:mm` minute event; no alarm |
| APP_OPENED | Exact app package name |
| LOCATION | `ENTERED` or `EXITED`; zone required |

At least one WHEN block is required. Multiple triggers are OR alternatives.

### IF blocks

Each condition has `kind`, a string `value`, and optional `subject` (defaults to `EVENT_TEXT` for older files). All conditions must match. Empty conditions mean no filter.

| ID | Meaning |
|---|---|
| EXACTLY | Case-sensitive whole text equals value |
| CONTAINS | Contains value |
| STARTS_WITH | Starts with value |
| ENDS_WITH | Ends with value |
| REGEX | Entire text matches a RE2 regular expression; no backreferences or lookaround |
| NOT_EQUALS | Whole value differs |
| GREATER_THAN | Numeric value is greater than value |
| LESS_THAN | Numeric value is less than value |
| AT_LEAST | Numeric value is greater than or equal to value |
| AT_MOST | Numeric value is less than or equal to value |

### Condition subjects

| Subject | Value |
|---|---|
| EVENT_TEXT | Text from the trigger |
| EVENT_SOURCE | Sender, app package or Bluetooth device name when available |
| BATTERY_PERCENT | Integer percentage |
| CHARGING | `true` or `false` |
| POWER_SAVE | `true` or `false` |
| WIFI_CONNECTED | `true` or `false` for default Wi-Fi transport |
| NETWORK_CONNECTED | `true` or `false` for default Internet-capable network |
| AIRPLANE_MODE | `true` or `false` |
| BLUETOOTH_ENABLED | `true` or `false` (may require permission) |
| SCREEN_ON | `true` or `false` |
| DEVICE_LOCKED | `true` or `false` |
| SECURE_LOCK_CONFIGURED | `true` or `false` (PIN, password or pattern configured) |
| MEDIA_VOLUME | Integer percentage |
| RINGER_MODE | `NORMAL`, `VIBRATE` or `SILENT` |
| LOCAL_TIME | Local `HH:mm` |
| DAY_OF_WEEK | Uppercase English weekday, e.g. `MONDAY` |

Unavailable state never matches, including `NOT_EQUALS`. Numerical comparisons need valid numbers.

### THEN blocks

Actions run in listed order; each has `kind` and a string `value`. Optional `recipient` is entered locally and cleared when importing or exporting. Background actions that open another app present a tap-to-continue notification. Message drafts never send automatically.

| ID | Value |
|---|---|
| LOCK | Empty; requires device-admin force-lock permission |
| NOTIFY | Notification message |
| VOLUME | Integer 0–100 (media volume) |
| PLAY_PAUSE | Empty |
| PLAY | Empty |
| PAUSE | Empty |
| NEXT_TRACK | Empty |
| PREVIOUS_TRACK | Empty |
| STOP_MEDIA | Empty |
| RING_VOLUME | Integer 0–100; Android may require DND access |
| NOTIFICATION_VOLUME | Integer 0–100; device-dependent |
| SET_RINGER_MODE | `NORMAL`, `VIBRATE` or `SILENT`; Android may require DND access |
| VIBRATE | Milliseconds 1–5000 |
| LAUNCH_APP | Android package name; background launches show a notification |
| BRIGHTNESS | Integer 0–100; requires system settings permission |
| AUTO_BRIGHTNESS | `ON` or `OFF`; requires modify settings |
| AUTO_ROTATE | `ON` or `OFF`; requires modify settings |
| SCREEN_TIMEOUT | Seconds 5–120; requires modify settings |
| FLASHLIGHT | `ON` or `OFF`; requires camera permission for torch control, no capture |
| OPEN_SETTINGS | `WIFI`, `BLUETOOTH`, `SOUND`, `DISPLAY`, `BATTERY`, `SECURITY`, `ACCESSIBILITY`, `LOCATION`, `AIRPLANE`, `APPS`, `NETWORK`, `DND`, or `NOTIFICATIONS`; opens settings UI only |
| APP_INFO | Android package name |
| OPEN_URL | HTTPS URL, opened by the user |
| OPEN_MAP | Address or place, opened in map app |
| OPEN_CAMERA | Empty; opens camera app UI |
| DRAFT_SMS | Message body; optional local `recipient` phone number; user sends in SMS app |
| DRAFT_WHATSAPP | Message body; optional local `recipient` value `BUSINESS` chooses WhatsApp Business; choose contact and send inside WhatsApp |
| DRAFT_EMAIL | Message body; optional local `recipient` email; user sends in mail app |
| SHARE_TEXT | Text; opens Android share sheet |
| DIAL_NUMBER | Empty; local `recipient` phone number opens dialler, does not place call |
| HOME | Empty; local triggers only |
| BACK | Empty; local triggers only |
| RECENTS | Empty; local triggers only |

For LOCATION, set `zone` to an object containing `latitude` (-90…90), `longitude` (-180…180), and `radius` (100–100000 metres). Otherwise set `zone` to null.

Direct Wi-Fi/Bluetooth/airplane-mode toggles, changing security credentials, reading WhatsApp chat history, hidden camera recording and unattended third-party message sending are not supported. Use the settings/app handoff blocks where Android requires a user action. No alarm integration.

### Logic blocks

| ID | Value |
|---|---|
| IF | `SUBJECT\|MATCH\|value` or `VAR:name\|MATCH\|value` |
| ELSE | Empty; optional alternative branch |
| END_IF | Empty; closes the matching IF |
| WAIT | Integer seconds 0–30; up to 60 seconds total per run |
| SET_VARIABLE | `name=value`; local to this run |
| ADD_NUMBER | `name=number`; adds to the variable (starts at zero) |

IF blocks may nest up to eight levels. Variables have no access to files, commands, or network requests. Waits are in-process and may be interrupted by Android stopping the app. Existing action lists work unchanged. Example:

```json
{"kind":"IF","value":"BATTERY_PERCENT|AT_MOST|20"}
```

Follow this block with the actions to run, an optional ELSE and alternative actions, and an END_IF. The simulator previews the selected action path without executing it. The editor can copy reusable groups from existing automations.

## AI prompt

Read this block library and generate a valid `.goose.json` file for my described automation. Use only listed block IDs and parameters. Do not generate executable code, invent permissions or add trusted senders. Leave all rules disabled. If something is unsupported, explain the limitation instead. Return the file for importing and editing in Goose Automations.
