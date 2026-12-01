package npc.tools;

import com.google.gson.JsonObject;
import java.util.List;
import static npc.tools.NpcEdits.*;
import static npc.tools.NpcPlan.*;

final class NpcDialogueOptions {
    record Settings(boolean available, String prompt, String lines, String reward, String rewardChoice, String repeat) {}
    private static final String DEFAULT_REPEAT = "You've already claimed this reward.";

    static Settings load(Book book, Target target, Dialogue simple) {
        var events = events(book, target);
        if (events.isEmpty()) return empty(true);
        if (events.size() != 1) return empty(false);
        var event = events.getFirst();
        var options = active(book, event);
        if (options == null) return empty(simple != null || refs(event.data(), "triggers").isEmpty());
        var rows = new StringBuilder();
        String reward = "", rewardChoice = "1", repeat = DEFAULT_REPEAT;
        int i = 0;
        for (var value : elements(options.data(), "options")) {
            i++;
            if (!value.isJsonObject()) return empty(false);
            var row = value.getAsJsonObject();
            var triggers = refs(row, "triggers");
            var reply = triggers.isEmpty() ? null : book.entries.get(triggers.getFirst());
            if (!triggers.isEmpty() && (reply == null || !reply.kind().equals("spoken"))) return empty(false);
            if (i > 1) rows.append('\n');
            rows.append(unplain(text(row, "text")));
            if (reply != null) rows.append(" | ").append(unplain(text(reply.data(), "text")));
            if (triggers.size() == 2) {
                var claimed = book.entries.get(triggers.get(1));
                var follow = refs(reply.data(), "triggers");
                var action = follow.size() == 1 ? book.entries.get(follow.getFirst()) : null;
                if (claimed == null || action == null) return empty(false);
                rewardChoice = Integer.toString(i);
                repeat = unplain(text(claimed.data(), "text"));
                if (action.kind().equals("console_run_command")) {
                    String[] command = text(action.data(), "command").split(" ");
                    if (command.length == 5 && command[0].equals("adminmusic") && command[1].equals("disc"))
                        reward = "disc:" + command[2];
                } else if (action.kind().equals("give_item")) reward = NpcAppearance.itemName(NpcAppearance.child(action.data(), "item"));
                if (reward.isEmpty()) return empty(false);
            }
        }
        return new Settings(true, unplain(text(options.data(), "text")), rows.toString(), reward, rewardChoice, repeat);
    }

    private static Settings empty(boolean available) {
        return new Settings(available, "", "", "", "1", DEFAULT_REPEAT);
    }

    static void save(Book book, Target target, Dialogue simple, Settings settings, Changes edits) {
        var original = load(book, target, simple);
        if (original.equals(settings)) return;
        if (!original.available()) throw new IllegalArgumentException("This NPC uses custom dialogue.");
        var found = events(book, target);
        boolean newEvent = found.isEmpty();
        if (newEvent && settings.lines().isBlank()) return;
        Entry event;
        if (newEvent) {
            String eventId = key(target.definition().id(), "choice_event");
            if (book.entries.containsKey(eventId)) throw new IllegalArgumentException("The dialogue event ID is already in use.");
            event = new Entry(edits.sequencePage(book), entry(eventId, "npc_tool_choice_event_" + eventId,
                    "entity_interact_event", obj("definition", target.definition().id(), "shiftType", "ANY",
                            "interactionType", "RIGHT_CLICK", "triggers", arr())));
        } else event = found.getFirst();
        var active = active(book, event);
        String backupId = key(event.id(), "choice_previous");
        if (settings.lines().isBlank()) {
            if (active == null) return;
            var backup = book.entries.get(backupId);
            if (backup == null || refs(backup.data(), "triggers").size() > 1)
                throw new IllegalArgumentException("The original dialogue link is missing.");
            var restored = edits.copy(event);
            restored.add("triggers", elements(backup.data(), "triggers").deepCopy());
            edits.update(event, restored);
            var dormant = edits.copy(backup);
            dormant.add("triggers", arr());
            edits.update(backup, dormant);
            return;
        }
        var rows = settings.lines().strip().lines().toList();
        if (rows.size() > 6) throw new IllegalArgumentException("Use up to six dialogue choices.");
        String prompt = checked(settings.prompt(), "a dialogue prompt", 300);
        int rewardAt = -1;
        if (!settings.reward().isBlank()) {
            try { rewardAt = Integer.parseInt(settings.rewardChoice().strip()) - 1; }
            catch (NumberFormatException ignored) {}
            if (rewardAt < 0 || rewardAt >= rows.size())
                throw new IllegalArgumentException("Set Reward choice to the number of one of the listed choices.");
        }
        String rewardAction = rewardAt == -1 ? "" : reward(book, event, settings.reward().strip(), edits);
        var options = arr();
        for (int i = 0; i < rows.size(); i++) {
            String[] parts = rows.get(i).split("\\|", 2);
            String choice = checked(parts[0], "a choice label", 70);
            String fact = key(event.id(), "choice_claimed");
            String reply = parts.length == 2 ? parts[1].strip() : "";
            if (i == rewardAt && reply.isEmpty()) throw new IllegalArgumentException("Add a reply to the reward choice.");
            var triggers = arr();
            if (!reply.isEmpty()) triggers.add(spoken(book, target, event, "reply_" + i, checked(reply, "a reply", 300),
                    i == rewardAt ? rewardAction : "", i == rewardAt ? fact : "", 0, edits));
            if (i == rewardAt) triggers.add(spoken(book, target, event, "repeat", checked(settings.repeat(), "a repeat reply", 300),
                    "", fact, 1, edits));
            options.add(obj("text", plain(choice), "criteria", arr(), "modifiers", arr(), "triggers", triggers));
        }
        if (active == null) {
            var previous = edits.copy(event);
            book.putHelper(event.page(), entry(backupId, "npc_tool_choice_previous_" + backupId, "random_trigger",
                    obj("amount", 1, "criteria", arr(), "modifiers", arr(), "triggers", elements(previous, "triggers").deepCopy())), edits);
        }
        String id = key(event.id(), "choices");
        book.putHelper(event.page(), entry(id, "npc_tool_choices_" + id, "option", obj("speaker", target.definition().id(),
                "text", plain(prompt), "duration", 1000, "options", options, "criteria", arr(), "modifiers", arr(), "triggers", arr())), edits);
        var next = edits.copy(event);
        next.add("triggers", arr(id));
        if (newEvent) edits.create(event.page(), next);
        else edits.update(event, next);
    }

    private static String reward(Book book, Entry event, String reward, Changes edits) {
        String fact = key(event.id(), "choice_claimed");
        book.putHelper(edits.staticPage(book), entry(fact, "npc_tool_choice_claimed_" + fact, "permanent_fact",
                obj("comment", "One-time NPC dialogue reward", "group", "")), edits);
        boolean disc = reward.startsWith("disc:");
        String id = key(event.id(), disc ? "choice_reward_disc" : "choice_reward_item");
        // The item and command entries use different blueprints and therefore different stable IDs.
        JsonObject action = obj("criteria", criteria(fact, 0), "modifiers", arr(obj("fact", fact, "operator", "=", "value", 1)), "triggers", arr());
        if (disc) {
            String name = reward.substring(5);
            if (!name.matches("[A-Za-z0-9_-]{1,80}")) throw new IllegalArgumentException("Enter a disc ID such as disc:MyCustomDisc.");
            action.addProperty("command", "adminmusic disc " + name + " %player_name% 1");
        } else action.add("item", NpcAppearance.item(reward, 1));
        book.putHelper(event.page(), entry(id, "npc_tool_choice_reward_" + id, disc ? "console_run_command" : "give_item", action), edits);
        return id;
    }

    private static String spoken(Book book, Target target, Entry event, String suffix, String reply,
                                 String follow, String fact, int value, Changes edits) {
        String id = key(event.id(), "choice_" + suffix);
        book.putHelper(event.page(), entry(id, "npc_tool_choice_" + suffix + "_" + id, "spoken",
                obj("text", plain(reply), "speaker", target.definition().id(), "duration", Math.max(800, Math.min(4200, reply.length() * 32)),
                        "criteria", fact.isEmpty() ? arr() : criteria(fact, value), "modifiers", arr(), "triggers", follow.isEmpty() ? arr() : arr(follow))), edits);
        return id;
    }

    private static com.google.gson.JsonArray criteria(String fact, int value) {
        return arr(obj("fact", fact, "operator", "==", "value", value));
    }

    private static List<Entry> events(Book book, Target target) {
        return book.entries.values().stream().filter(e -> e.kind().equals("entity_interact_event")
                && text(e.data(), "definition").equals(target.definition().id())).toList();
    }

    private static Entry active(Book book, Entry event) {
        var roots = refs(event.data(), "triggers");
        if (roots.size() != 1 || !roots.getFirst().equals(key(event.id(), "choices"))) return null;
        var options = book.entries.get(roots.getFirst());
        return options != null && options.kind().equals("option") ? options : null;
    }

    private static String checked(String input, String label, int limit) {
        String value = input.strip();
        if (value.isEmpty() || value.length() > limit || value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Enter " + label + " with up to " + limit + " characters.");
        return value;
    }

    private static String unplain(String text) { return text.replaceAll("\\\\([\\\\<])", "$1"); }
}
