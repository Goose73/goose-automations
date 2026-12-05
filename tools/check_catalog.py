"""Keep the public block schema and Kotlin enum IDs in sync."""
import json
import re
from pathlib import Path

root = Path(__file__).resolve().parents[1]
library = root / "block-library"
schema = json.loads((library / "schema.json").read_text())["$defs"]
engine = (root / "app/src/main/java/uk/goose/automations/Engine.kt").read_text()
ids = {
    "Trigger": schema["rule"]["properties"]["triggers"]["items"]["enum"],
    "Action": schema["action"]["properties"]["kind"]["enum"],
    "Subject": schema["condition"]["properties"]["subject"]["enum"],
    "Match": schema["condition"]["properties"]["kind"]["enum"],
}
for name, expected in ids.items():
    body = re.search(r"enum class " + name + r"[^\{]*\{([^}]+)\}", engine, re.S).group(1)
    actual = re.findall(r"\b([A-Z][A-Z_]+)\s*(?:\(|,|$)", body.strip())
    assert set(actual) == set(expected), f"{name} schema and runtime disagree"
    print(f"{name}: {len(actual)} IDs match")
for example in library.glob("*.goose.json"):
    data = json.loads(example.read_text())
    assert data["format"] == "goose.automations.blocks" and data["version"] == 1
    for rule in data["automations"]:
        assert rule["name"] and rule["triggers"] and rule["actions"]
        assert set(rule["triggers"]) <= set(ids["Trigger"])
        for condition in rule["conditions"]:
            assert condition["kind"] in ids["Match"] and condition.get("subject", "EVENT_TEXT") in ids["Subject"]
        for action in rule["actions"]:
            assert action["kind"] in ids["Action"]
    print(f"{example.name}: valid block IDs")
