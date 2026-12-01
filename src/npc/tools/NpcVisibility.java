package npc.tools;

import java.util.List;
import static npc.tools.NpcEdits.*;
import static npc.tools.NpcPlan.*;

final class NpcVisibility {
    enum Mode { EVERYONE, EQUALS, DIFFERS, CUSTOM }
    record Rule(Mode mode, String fact, String value) {}

    static Rule load(Book book, Target target) {
        var owner = target.instance();
        String id = id(owner);
        var parents = book.entries.values().stream().filter(e -> refs(e.data(), "children").contains(owner.id())).toList();
        if (parents.isEmpty()) return new Rule(Mode.EVERYONE, "", "1");
        if (parents.size() != 1 || !parents.getFirst().id().equals(id) || !parents.getFirst().kind().equals("criteria_audience"))
            return new Rule(Mode.CUSTOM, "", "1");
        var filter = parents.getFirst().data();
        var criteria = elements(filter, "criteria");
        if (criteria.size() != 1 || !criteria.get(0).isJsonObject() || refs(filter, "children").size() != 1)
            return new Rule(Mode.CUSTOM, "", "1");
        var rule = criteria.get(0).getAsJsonObject();
        if (!text(rule, "operator").equals("==") || !rule.has("value") || !rule.get("value").isJsonPrimitive())
            return new Rule(Mode.CUSTOM, "", "1");
        boolean inverted = filter.has("inverted") && filter.get("inverted").getAsBoolean();
        return new Rule(inverted ? Mode.DIFFERS : Mode.EQUALS, text(rule, "fact"), rule.get("value").getAsString());
    }

    static void save(Book book, Target target, Rule rule, Changes edits) {
        var current = load(book, target);
        if (current.equals(rule)) return;
        if (current.mode() == Mode.CUSTOM || rule.mode() == Mode.CUSTOM)
            throw new IllegalArgumentException("This NPC already belongs to a custom audience.");
        var owner = target.instance();
        String id = id(owner);
        if (rule.mode() == Mode.EVERYONE) {
            var existing = book.entries.get(id);
            if (current.mode() == Mode.EVERYONE) return;
            var next = edits.copy(existing);
            next.add("children", arr());
            edits.update(existing, next);
            return;
        }
        var fact = resolveFact(book, rule.fact().strip());
        int value;
        try {
            value = Integer.parseInt(rule.value().strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter a whole number for the fact value.");
        }
        var filter = entry(id, "npc_tool_visibility_" + id, "criteria_audience", obj("children", arr(owner.id()),
                "criteria", arr(obj("fact", fact.id(), "operator", "==", "value", value)),
                "inverted", rule.mode() == Mode.DIFFERS));
        book.putHelper(owner.page(), filter, edits);
    }

    static List<Entry> facts(Book book) {
        return book.entries.values().stream().filter(e -> e.kind().endsWith("_fact")).toList();
    }

    private static Entry resolveFact(Book book, String input) {
        var matches = facts(book).stream().filter(e -> input.equals(e.id()) || input.equalsIgnoreCase(text(e.data(), "name"))).toList();
        if (matches.size() != 1) throw new IllegalArgumentException("Select an existing Typewriter fact by its name or ID.");
        return matches.getFirst();
    }

    private static String id(Entry instance) { return key(instance.id(), "visibility"); }
}
