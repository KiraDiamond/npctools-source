# NPC Tools source

[Download and install NPC Tools](https://github.com/KiraDiamond/npctools)

This is the Fabric client mod for editing Typewriter NPCs in Minecraft 1.21.11.

Sneak-right-click an NPC with a carrot on a stick to open its editor. Use **F8 → Find NPC** to edit an NPC that is hidden from you.

To create an NPC, sneak-right-click the block it should stand on with a carrot on a stick, or use **F8 → New NPC**. Set the name, skin username, and color, then select **Stage NPC** followed by **Publish changes**.

**Movement** uses Typewriter's Road Network extension. Create or select a road network, publish it, then use **Edit roads and exclusions** to mark the walkable route. For an ordered patrol, stage and publish **Patrol** before opening **Pick patrol stops**. Publish again after picking the stops.

## Build from source

Install a JDK 21 or newer and Python 3.9 or newer. Make sure `java`, `javac`, and `jar` are on your PATH. From the repository folder, run:

```sh
python build.py
```

On systems where Python 3 is installed as `python3`, use `python3 build.py`. The first build downloads dependencies from Mojang and Fabric and saves the mod JAR in `build/`.

Run `python smoke.py` after building to test NPC imports, edits, commands, and publishing against a local mock Typewriter server.
