# NPC Tools source

[Download and install NPC Tools](https://github.com/KiraDiamond/npctools)

This is the Fabric client mod for editing Typewriter NPCs in Minecraft 1.21.11.

## Build from source

Install a JDK 21 or newer and Python 3.9 or newer. Make sure `java`, `javac`, and `jar` are on your PATH. From the repository folder, run:

```sh
python build.py
```

On systems where Python 3 is installed as `python3`, use `python3 build.py`. The first build downloads dependencies from Mojang and Fabric and saves the mod JAR in `build/`.

Run `python smoke.py` after building to test NPC imports, edits, commands, and publishing against a local mock Typewriter server.
