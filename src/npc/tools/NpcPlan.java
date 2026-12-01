package npc.tools;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

record NpcPlan(String id, String name, String color, String skin, String world, double x,
               double y, double z, double yaw, double pitch, String pose, String look,
               String dialogue, List<String> lines, String disc) {
    private static final Set<String> FIELDS = Set.of("id", "name", "color", "skin", "world", "x",
            "y", "z", "yaw", "pitch", "pose", "look", "dialogue", "lines", "disc");

    static NpcPlan parse(String clipboard) {
        if (clipboard.length() > 16_384) throw new IllegalArgumentException("NPC spec is too large.");
        String text = clipboard.strip();
        if (text.startsWith("\uFEFF")) text = text.substring(1).strip();
        if (text.startsWith("\u0060\u0060\u0060") && text.endsWith("\u0060\u0060\u0060")) {
            int newline = text.indexOf('\n');
            if (newline < 0 || newline + 1 > text.length() - 3)
                throw new IllegalArgumentException("Paste one JSON object in the code block.");
            text = text.substring(newline + 1, text.length() - 3).strip();
        }
        JsonObject o;
        try {
            o = JsonParser.parseString(text).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Copy one valid JSON object, optionally in a Markdown code block.");
        }
        return validate(o, false);
    }

    static NpcPlan create(String id, String name, String skin, String color, String world, NpcEdits.Point position,
                          NpcSeat.Facing facing, String pose, String greeting) {
        var lines = greeting.isBlank() ? arr() : arr(greeting);
        return validate(obj("id", id, "name", name, "skin", skin, "color", color.isBlank() ? "#FFFFFF" : color,
                "world", world, "x", position.x(), "y", position.y(), "z", position.z(), "yaw", facing.yaw,
                "pose", pose, "look", "none", "lines", lines), true);
    }

    static String defaultWorld(String dimension) {
        return switch (dimension) {
            case "minecraft:overworld" -> "world";
            case "minecraft:the_nether" -> "world_nether";
            case "minecraft:the_end" -> "world_the_end";
            default -> dimension;
        };
    }

    private static NpcPlan validate(JsonObject o, boolean allowNoLines) {
        if (!FIELDS.containsAll(o.keySet())) throw new IllegalArgumentException("The plan contains unsupported fields.");
        String id = word(o, "id", null, "[a-z][a-z0-9_]{1,31}");
        String name = string(o, "name", null, 48);
        String color = word(o, "color", "#FFFFFF", "#[0-9a-fA-F]{6}");
        String skin = word(o, "skin", "", "(?:[a-zA-Z0-9_]{1,16})?");
        String world = word(o, "world", "world", "[a-zA-Z0-9_.:/-]{1,80}");
        String pose = word(o, "pose", "standing", "standing|sitting|crouching");
        String look = word(o, "look", "closest", "none|closest|each");
        String dialogue = word(o, "dialogue", "random", "random|sequence");
        String disc = word(o, "disc", "", "(?:[a-zA-Z0-9_-]{1,48})?");
        var values = o.get("lines");
        if (values == null || !values.isJsonArray() || (!allowNoLines && values.getAsJsonArray().isEmpty())
                || values.getAsJsonArray().size() > 12)
            throw new IllegalArgumentException("Supply between 1 and 12 dialogue lines.");
        var lines = new ArrayList<String>();
        for (var value : values.getAsJsonArray()) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
                throw new IllegalArgumentException("Each dialogue line must be text.");
            String line = value.getAsString().strip();
            if (line.isEmpty() || line.length() > 300 || line.codePoints().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Each dialogue line must have 1–300 characters without line breaks.");
            lines.add(line);
        }
        return new NpcPlan(id, name, color, skin, world,
                number(o,"x",null,30_000_000), number(o,"y",null,2048), number(o,"z",null,30_000_000),
                number(o,"yaw",0d,360), number(o,"pitch",0d,90), pose, look, dialogue, List.copyOf(lines), disc);
    }

    private static String word(JsonObject o, String key, String fallback, String regex) {
        String s = string(o, key, fallback, 100);
        if (!s.matches(regex)) throw new IllegalArgumentException("Invalid " + key + ".");
        return s;
    }

    private static String string(JsonObject o, String key, String fallback, int max) {
        if (!o.has(key) && fallback != null) return fallback;
        var element = o.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Supply " + key + " as text.");
        String s = element.getAsString().strip();
        if ((s.isEmpty() && (fallback == null || !fallback.isEmpty())) || s.length() > max
                || s.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid " + key + ".");
        return s;
    }

    private static double number(JsonObject o, String key, Double fallback, double limit) {
        if (!o.has(key) && fallback != null) return fallback;
        var value = o.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Supply " + key + " as a number.");
        double n = value.getAsDouble();
        if (!Double.isFinite(n) || Math.abs(n) > limit) throw new IllegalArgumentException("Invalid " + key + ".");
        return n == 0 ? 0 : n;
    }

    List<JsonObject> pages(JsonObject signedSkin) {
        JsonArray manifest = new JsonArray(), sequence = new JsonArray(), facts = new JsonArray();
        String poseRef = pose.equals("standing") ? "" : add(manifest, "pose", "pose_data",
                obj("pose", pose.toUpperCase(Locale.ROOT), "priorityOverride", obj("enabled", false, "value", 0)));
        String def = add(manifest, "definition", "npc_definition", obj("displayName", "<" + color + ">"
                + plain(name) + "</" + color + ">", "skin", signedSkin, "data", poseRef.isEmpty() ? arr() : arr(poseRef)));
        String activity = look.equals("none") ? "" : add(manifest, "look", "look_close_activity", obj());
        boolean perViewer = look.equals("each");
        add(manifest, "instance", perViewer ? "individual_advanced_entity_instance" : "npc_instance",
                obj("definition", def, "spawnLocation", obj("world", world, "x", x, "y", y, "z", z,
                        "yaw", yaw, "pitch", pitch), "activity", activity, perViewer ? "children" : "data", arr()));

        String reward = "";
        if (!disc.isEmpty()) {
            String claim = add(facts, "disc_claimed", "permanent_fact", obj("comment", "One music disc per player", "group", ""));
            reward = add(sequence, "give_disc", "console_run_command", obj(
                    "command", "adminmusic disc " + disc + " %player_name% 1",
                    "criteria", arr(obj("fact", claim, "operator", "==", "value", 0)),
                    "modifiers", arr(obj("fact", claim, "operator", "=", "value", 1)), "triggers", arr()));
        }
        boolean random = dialogue.equals("random") && lines.size() > 1;
        JsonArray spoken = new JsonArray();
        String next = reward;
        for (int i = lines.size() - 1; i >= 0; i--) {
            String text = lines.get(i);
            String follow = random ? reward : next;
            next = add(sequence, "line_" + (i + 1), "spoken",
                    obj("speaker", def, "text", plain(text), "duration", Math.max(800, Math.min(4200, text.length() * 32)),
                        "criteria", arr(), "modifiers", arr(), "triggers", follow.isEmpty() ? arr() : arr(follow)));
            spoken.add(next);
        }
        if (random) {
            next = add(sequence, "random_dialogue", "random_trigger", obj("amount", 1,
                    "criteria", arr(), "modifiers", arr(), "triggers", spoken));
        }
        if (!lines.isEmpty()) add(sequence, "right_click", "entity_interact_event", obj("definition", def, "shiftType", "ANY",
                "interactionType", "RIGHT_CLICK", "triggers", arr(next)));
        var pages = new ArrayList<JsonObject>();
        if (!facts.isEmpty()) pages.add(page("static", "Facts", facts));
        if (!sequence.isEmpty()) pages.add(page("sequence", "Dialogue", sequence));
        pages.add(page("manifest", "NPC", manifest));
        return List.copyOf(pages);
    }

    private String add(JsonArray list, String suffix, String type, JsonObject properties) {
        String key = key(suffix);
        properties.addProperty("id", key);
        properties.addProperty("name", id + "_" + suffix);
        properties.addProperty("blueprintId", type);
        properties.addProperty("type", type);
        list.add(properties);
        return key;
    }

    private JsonObject page(String kind, String label, JsonArray entries) {
        return obj("id", key("page_" + kind), "name", id + " " + label, "type", kind,
                "chapter", "npc_tools", "priority", 0, "entries", entries);
    }

    private String key(String suffix) {
        return UUID.nameUUIDFromBytes(("minecraft-npc-ai-v1:" + id + ":" + suffix)
                .getBytes(StandardCharsets.UTF_8)).toString().replace("-", "").substring(0, 15);
    }

    static String plain(String s) {
        return s.replace("\\", "\\\\").replace("<", "\\<").replace("%", "％");
    }

    static JsonObject obj(Object... pairs) {
        var object = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2) object.add((String) pairs[i], json(pairs[i + 1]));
        return object;
    }

    static JsonArray arr(Object... elements) {
        var array = new JsonArray();
        for (var element : elements) array.add(json(element));
        return array;
    }

    private static JsonElement json(Object value) {
        if (value instanceof JsonElement element) return element;
        if (value instanceof Number n) return new JsonPrimitive(n);
        if (value instanceof Boolean b) return new JsonPrimitive(b);
        return new JsonPrimitive((String) value);
    }
}
