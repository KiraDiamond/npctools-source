package npc.tools;

import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class Smoke {
    public static void main(String[] args) throws Exception {
        String sample = Files.readString(Path.of(args[0])).strip();
        var plan = NpcPlan.parse("\u0060\u0060\u0060json\n" + sample + "\n\u0060\u0060\u0060");
        var pages = plan.pages(NpcPlan.obj("texture", "", "signature", ""));
        var entries = new HashMap<String, JsonObject>();
        for (var page : pages) for (var row : page.getAsJsonArray("entries")) {
            var entry = row.getAsJsonObject();
            entries.put(entry.get("id").getAsString(), entry);
        }
        var random = only(entries, "random_trigger");
        var interaction = only(entries, "entity_interact_event");
        var reward = only(entries, "console_run_command");
        var fact = only(entries, "permanent_fact");
        var instance = only(entries, "individual_advanced_entity_instance");
        if (!interaction.getAsJsonArray("triggers").get(0).equals(random.get("id"))
                || random.get("amount").getAsInt() != 1 || random.getAsJsonArray("triggers").size() != 3
                || instance.getAsJsonObject("spawnLocation").get("y").getAsDouble() != 105.5
                || !reward.getAsJsonArray("criteria").get(0).getAsJsonObject().get("fact").equals(fact.get("id"))
                || reward.getAsJsonArray("criteria").get(0).getAsJsonObject().get("value").getAsInt() != 0
                || reward.getAsJsonArray("modifiers").get(0).getAsJsonObject().get("value").getAsInt() != 1) {
            throw new AssertionError("Incorrect generated Typewriter entries");
        }
        for (var trigger : random.getAsJsonArray("triggers")) {
            if (!entries.get(trigger.getAsString()).getAsJsonArray("triggers").get(0).equals(reward.get("id")))
                throw new AssertionError("Random branch misses reward");
        }
        reject(sample.replace("example_disc", "disk\nstop"));
        reject(sample.replace("\"look\": \"each\"", "\"command\": \"op\""));
        var sequential = NpcPlan.parse(sample.replace("\"random\"", "\"sequence\"")).pages(NpcPlan.obj());
        if (sequential.toString().contains("\"random_trigger\"")) throw new AssertionError("Sequence became random");

        var dispatcher = new CommandDispatcher<Object>();
        NpcCommandTree.addSuggestions(dispatcher);
        var completions = dispatcher.getCompletionSuggestions(dispatcher.parse("npctools p", new Object())).get();
        if (!completions.getList().stream().map(s -> s.getText()).toList().equals(List.of("preview", "publish")))
            throw new AssertionError("NPC Tools commands do not complete");
        var pageMap = new LinkedHashMap<String, JsonObject>();
        pages.forEach(page -> pageMap.put(page.get("id").getAsString(), page.deepCopy()));
        var viewer = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        String definition = instance.get("definition").getAsString();
        var entity = UUID.nameUUIDFromBytes(("typewriter:npc:" + viewer + ":" + definition + ":0")
                .getBytes(StandardCharsets.UTF_8));
        var hit = new NpcEdits.Hit(viewer, entity, "minecraft:overworld", new NpcEdits.Point(-732, 105.5, 194));
        var book = new NpcEdits.Book(pageMap);
        var selected = book.find(hit);
        var move = book.move(selected, new NpcEdits.Point(-730.5, 104.5, 190.5));
        require(move.changes().stream().anyMatch(c -> c.create() && c.entry().has("pose")
                && c.entry().get("pose").getAsString().equals("STANDING")), "Move must put NPC in a standing pose");
        require(move.changes().stream().anyMatch(c -> c.entry().has("spawnLocation")
                && c.entry().getAsJsonObject("spawnLocation").get("y").getAsDouble() == 104.5), "Block height was lost");
        var draft = book.draft(selected);
        require(draft.lines().equals(List.of("line 1", "line 2", "line 3")), "Numbered random lines are out of order");
        require(draft.position().equals(hit.position()), "Editor must display the stored spawn coordinates");
        var coords = NpcEdits.Point.parse(" -730.125 ", "105.5625", "192.75");
        var manual = book.save(draft, draft.pose(), coords, draft.random(), draft.lines());
        require(manual.changes().size() == 1, "Manual position change must preserve pose and dialogue");
        var manualSpawn = manual.changes().getFirst().entry().getAsJsonObject("spawnLocation");
        require(manualSpawn.get("x").getAsDouble() == -730.125
                && manualSpawn.get("y").getAsDouble() == 105.5625
                && manualSpawn.get("world").getAsString().equals("world")
                && manualSpawn.get("yaw").equals(instance.getAsJsonObject("spawnLocation").get("yaw")),
                "Manual coordinates lost precision, world, or facing");
        try {
            NpcEdits.Point.parse("NaN", "120", "0");
            throw new AssertionError("Invalid coordinate accepted");
        } catch (IllegalArgumentException expected) {}
        var edit = book.save(draft, "CROUCHING", draft.position(), false, List.of("first", "second", "third", "fourth"));
        require(edit.changes().stream().noneMatch(c -> c.entry().get("id").equals(reward.get("id"))),
                "Dialogue editing must leave the guarded disc reward alone");
        for (var change : edit.changes()) {
            var rows = pageMap.get(change.page()).getAsJsonArray("entries");
            if (!change.create()) rows.asList().removeIf(e -> e.getAsJsonObject().get("id").equals(change.entry().get("id")));
            rows.add(change.entry());
        }
        var changedBook = new NpcEdits.Book(pageMap);
        var changed = changedBook.draft(changedBook.find(hit));
        require(changed.lines().equals(List.of("first", "second", "third", "fourth"))
                && !changed.random() && changed.pose().equals("CROUCHING")
                && changed.dialogue().tail().equals(reward.get("id").getAsString()), "Edited flow is invalid");
        var randomAgain = changedBook.save(changed, "SITTING", changed.position(), true, List.of("one", "two"));
        require(randomAgain.changes().stream().anyMatch(c -> c.entry().get("type").getAsString().equals("random_trigger")
                && c.entry().getAsJsonArray("triggers").size() == 2), "Could not switch back to random");
        try {
            changedBook.find(new NpcEdits.Hit(viewer, new UUID(9, 9), hit.dimension(), hit.position()));
            throw new AssertionError("A non-NPC UUID matched a Typewriter instance");
        } catch (IllegalArgumentException expected) {}

        var defaultEndpoint = TypewriterLink.Address.from("http://127.0.0.1:9090/#/connect?host=127.0.0.1"
                + "&token=12345678-1234-1234-1234-123456789abc");
        if (!defaultEndpoint.endpoint().equals("127.0.0.1:9092"))
            throw new AssertionError("Editor links without a socket port must use 9092");
        var endpoint = TypewriterLink.Address.from("http://127.0.0.1:9090/#/connect?host=127.0.0.1&port="
                + args[1] + "&token=12345678-1234-1234-1234-123456789abc");
        try (var link = TypewriterLink.open(endpoint)) {
            if (!link.pages().isEmpty() || !link.stagingState().equals("published"))
                throw new AssertionError("Initial Typewriter fetch failed");
            for (var page : pages) link.create(page);
            if (link.pages().size() != 3) throw new AssertionError("Imported pages missing");
            link.apply(move.changes().stream().filter(NpcEdits.Change::create).findFirst().orElseThrow());
            link.apply(move.changes().stream().filter(c -> !c.create()).findFirst().orElseThrow());
            var loaded = TypewriterPublisher.snapshot(link.pages());
            require(!TypewriterPublisher.approvalRequired(loaded, loaded, null), "Local edits should publish without another prompt");
            require(TypewriterPublisher.approvalRequired(loaded, null, null), "Combined drafts must require approval");
            require(!TypewriterPublisher.approvalRequired(loaded, null, loaded), "Reviewed drafts must be publishable");
            try {
                TypewriterPublisher.approvalRequired(loaded, null, Map.of());
                throw new AssertionError("Changed drafts must require a fresh review");
            } catch (IllegalArgumentException expected) {}
            TypewriterPublisher.publish(link, endpoint, loaded);
        }
        System.out.println("Typewriter import, NPC editing, command completion and publish checks passed.");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void reject(String input) {
        try {
            NpcPlan.parse(input);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Unexpected accepted fields");
    }

    private static JsonObject only(Map<String, JsonObject> entries, String kind) {
        return entries.values().stream().filter(e -> e.get("type").getAsString().equals(kind)).findFirst().orElseThrow();
    }
}
