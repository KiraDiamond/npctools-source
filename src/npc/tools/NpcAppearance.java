package npc.tools;

import com.google.gson.JsonObject;
import java.util.Locale;
import java.util.regex.Pattern;
import static npc.tools.NpcEdits.*;
import static npc.tools.NpcPlan.*;

final class NpcAppearance {
    private static final Pattern COLOR = Pattern.compile("^<(#[0-9a-fA-F]{6})>");

    record Style(String name, String color, String item, String sound) {}
    record Edit(Style style, String username) {}

    static Style load(Book book, Target target) {
        var definition = target.definition().data();
        var color = COLOR.matcher(text(definition, "displayName"));
        var gear = book.entries.get(key(gearOwner(target).id(), "held_item"));
        String item = "";
        if (gear != null && refs(gearOwner(target).data(), "data").contains(gear.id())) {
            item = itemName(child(child(gear.data(), "equipment"), "MAIN_HAND"));
        }
        var sound = child(child(definition, "sound"), "soundId");
        return new Style(target.name(), color.find() ? color.group(1) : "", item,
                text(sound, "type").equals("default") ? text(sound, "value") : "");
    }

    static void save(Book book, Target target, Style original, Edit edit, JsonObject skin, Changes changes) {
        var style = edit.style();
        var definition = target.definition();
        var next = changes.copy(definition);
        if (!style.name().equals(original.name()) || !style.color().equals(original.color())) {
            String name = style.name().strip();
            String color = style.color().strip();
            if (name.isEmpty() || name.length() > 48 || name.codePoints().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Use a name between 1 and 48 characters.");
            if (!color.isEmpty() && !color.matches("#[0-9a-fA-F]{6}"))
                throw new IllegalArgumentException("Enter a name color such as #FFB6C1.");
            String safe = plain(name);
            next.addProperty("displayName", color.isEmpty() ? safe : "<" + color + ">" + safe + "</" + color + ">");
        }
        if (skin != null) next.add("skin", skin);
        if (!style.sound().equals(original.sound())) {
            String sound = style.sound().strip();
            if (!sound.isEmpty() && !sound.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
                throw new IllegalArgumentException("Enter a sound ID such as minecraft:entity.villager.ambient.");
            next.add("sound", obj("soundId", obj("type", "default", "value", sound),
                    "soundSource", obj("type", "self"), "track", "VOICE", "volume", 1, "pitch", 1));
        }
        changes.update(definition, next);
        if (!style.item().equals(original.item())) setItem(book, target, style.item(), changes);
    }

    private static void setItem(Book book, Target target, String item, Changes changes) {
        var owner = gearOwner(target);
        if (owner.equals(target.definition()) && book.entries.values().stream().filter(e ->
                text(e.data(), "definition").equals(owner.id()) && e.kind().endsWith("instance")).count() > 1)
            throw new IllegalArgumentException("This NPC shares its equipment definition with another NPC.");
        String id = key(owner.id(), "held_item");
        var next = changes.copy(owner);
        var data = arr(refs(next, "data").stream().filter(ref -> !ref.equals(id)).toArray());
        if (!item.isBlank()) {
            book.putHelper(owner.page(), entry(id, "npc_tool_held_item_" + id, "equipment_data",
                    obj("equipment", obj("MAIN_HAND", item(item, 1)), "priorityOverride", obj("enabled", true, "value", 1000001))), changes);
            data.add(id);
        }
        next.add("data", data);
        changes.update(owner, next);
    }

    static JsonObject item(String input, int amount) {
        String id = input.strip().toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
        if (!id.matches("[a-z0-9_]{1,80}") || id.equals("air"))
            throw new IllegalArgumentException("Enter a vanilla item ID such as minecraft:music_disc_cat.");
        var components = arr(obj("case", "material", "value", obj("material", id.toUpperCase(Locale.ROOT))));
        if (amount != 1) components.add(obj("case", "amount", "value", obj("amount", amount)));
        return obj("case", "custom_item", "value", obj("components", components));
    }

    static String itemName(JsonObject item) {
        for (var component : elements(child(item, "value"), "components")) {
            if (!component.isJsonObject()) continue;
            String material = text(child(component.getAsJsonObject(), "value"), "material");
            if (!material.isEmpty()) return "minecraft:" + material.toLowerCase(Locale.ROOT);
        }
        return "";
    }

    static JsonObject child(JsonObject parent, String key) {
        var value = parent.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }

    private static Entry gearOwner(Target target) {
        return target.instance().kind().equals("npc_instance") || target.instance().kind().equals("player_instance")
                ? target.instance() : target.definition();
    }
}
