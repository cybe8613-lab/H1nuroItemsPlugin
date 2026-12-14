# HinuroItems 1.2.0

Paper 1.21.11 / Java 21.

## Build
Run `mvn clean package`. GitHub Actions also builds the JAR and publishes it as an Artifact.

## Commands
- `/hi create <id>` — creates a custom item from the item in your main hand.
- `/hi edit <id>` — opens the GUI editor.
- `/hi give <id> <player>` — gives an item.
- `/hi list` — lists item IDs.
- `/hi reload` — reloads item YAML files.

Permission: `hinuroitems.admin` (default OP).

## GUI
The editor supports name, lore, material, player-head owner, Base64 skin texture, glow, cooldown,
trigger toggling, and multiple actions (POTION, SOUND, MESSAGE, TITLE, COMMAND). Chat prompts
are used for text fields. Use the action buttons to edit value/extra parameter, cycle action type, adjust potion duration/amplifier, and add/delete multiple actions.

## Trigger notes
- RIGHT_CLICK / LEFT_CLICK: use the custom item in the main hand.
- OFFHAND_SHIFT: sneak and right-click while holding the custom item in the offhand.
- SNEAK: toggle sneak while holding the custom item in the main hand.

This is a first complete implementation, but test on a staging Paper server before production.
Console commands execute as console; use `{player}` in commands to insert the player's name.
