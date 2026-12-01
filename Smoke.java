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
        checkCreator();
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
        var manual = book.save(draft, draft.pose(), coords, null, draft.lookMode(), draft.random(), draft.lines());
        require(manual.changes().size() == 1, "Manual position change must preserve pose and dialogue");
        var manualSpawn = manual.changes().getFirst().entry().getAsJsonObject("spawnLocation");
        require(manualSpawn.get("x").getAsDouble() == -730.125
                && manualSpawn.get("y").getAsDouble() == 105.5625
                && manualSpawn.get("world").getAsString().equals("world")
                && manualSpawn.get("yaw").equals(instance.getAsJsonObject("spawnLocation").get("yaw")),
                "Manual coordinates lost precision, world, or facing");
        var seatBlock = new NpcEdits.Point(-732, 105, 194);
        var directions = NpcSeat.Facing.values();
        var offsets = new NpcEdits.Point[] {new NpcEdits.Point(-731.5, 105.5, 194.25),
                new NpcEdits.Point(-731.25, 105.5, 194.5), new NpcEdits.Point(-731.5, 105.5, 194.75),
                new NpcEdits.Point(-731.75, 105.5, 194.5)};
        for (int i = 0; i < directions.length; i++) {
            var facing = directions[i];
            require(NpcSeat.Facing.fromYaw(facing.yaw) == facing, "Stored yaw did not round-trip");
            require(NpcSeat.Surface.BLOCK.position(seatBlock, facing).equals(new NpcEdits.Point(-731.5, 106, 194.5)),
                    "Full block seats must stay centered");
            require(NpcSeat.Surface.SLAB.position(seatBlock, facing).equals(offsets[i]), "Incorrect slab height or offset");
            require(NpcSeat.Surface.STAIR.position(seatBlock, facing).equals(offsets[i]), "Incorrect stair height or offset");
        }
        var stairSeat = NpcSeat.Surface.STAIR.position(seatBlock, NpcSeat.Facing.EAST);
        var seated = book.save(draft, "SITTING", stairSeat, NpcSeat.Facing.EAST, draft.lookMode(), draft.random(), draft.lines());
        require(seated.changes().size() == 1, "Seat selection must only update the spawn position");
        var seatSpawn = seated.changes().getFirst().entry().getAsJsonObject("spawnLocation");
        require(seatSpawn.get("yaw").getAsInt() == -90 && seatSpawn.get("x").getAsDouble() == -731.25
                && seatSpawn.get("y").getAsDouble() == 105.5 && seatSpawn.get("z").getAsDouble() == 194.5,
                "Seat placement lost its facing, offset or surface height");
        checkDialogueLook(hit, pageMap, book, draft, seatBlock);
        checkEditorTabs(pageMap, draft.target().name());
        try {
            NpcEdits.Point.parse("NaN", "120", "0");
            throw new AssertionError("Invalid coordinate accepted");
        } catch (IllegalArgumentException expected) {}
        var edit = book.save(draft, "CROUCHING", draft.position(), null, draft.lookMode(), false,
                List.of("first", "second", "third", "fourth"));
        require(edit.changes().stream().noneMatch(c -> c.entry().get("id").equals(reward.get("id"))),
                "Dialogue editing must leave the guarded disc reward alone");
        apply(pageMap, edit.changes());
        var changedBook = new NpcEdits.Book(pageMap);
        var changed = changedBook.draft(changedBook.find(hit));
        require(changed.lines().equals(List.of("first", "second", "third", "fourth"))
                && !changed.random() && changed.pose().equals("CROUCHING")
                && changed.dialogue().tail().equals(reward.get("id").getAsString()), "Edited flow is invalid");
        var randomAgain = changedBook.save(changed, "SITTING", changed.position(), null, changed.lookMode(), true,
                List.of("one", "two"));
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
            link.requireRoadNetwork();
            link.openRouteEditor(new NpcRoutes.Content(new NpcEdits.Entry("roads", NpcPlan.obj("id", "plaza")), false));
            link.openRouteEditor(new NpcRoutes.Content(new NpcEdits.Entry("npc", NpcPlan.obj("id", "patrol")), true));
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

    private static void checkCreator() {
        var position = new NpcEdits.Point(-10.5, 70.5, 22.5);
        var stagedSkin = NpcPlan.obj("texture", "example-texture", "signature", "example-signature");
        var plan = NpcPlan.create("new_host", "Station Host", "ExampleUser", "#FFB6C1",
                NpcPlan.defaultWorld("minecraft:the_nether"), position, NpcSeat.Facing.EAST, "sitting", "Welcome!");
        require(plan.skin().equals("ExampleUser") && plan.world().equals("world_nether") && plan.yaw() == -90,
                "Creator lost the requested profile, world or facing");
        var pages = new LinkedHashMap<String, JsonObject>();
        plan.pages(stagedSkin).forEach(page -> pages.put(page.get("id").getAsString(), page));
        var book = new NpcEdits.Book(pages);
        var draft = book.draft(book.find("Station Host"));
        require(draft.pose().equals("SITTING") && draft.position().equals(position)
                && draft.lines().equals(List.of("Welcome!")) && draft.extras().appearance().color().equals("#FFB6C1")
                && draft.target().definition().data().get("skin").equals(stagedSkin), "Creator fields did not survive staging");
        var silent = NpcPlan.create("silent_host", "Silent Host", "", "", "world", position,
                NpcSeat.Facing.NORTH, "standing", "");
        require(silent.pages(stagedSkin).size() == 1 && silent.color().equals("#FFFFFF"),
                "An NPC without a greeting should only stage its NPC page");
        try {
            NpcPlan.create("new_host", "Station Host", "bad user", "#FFB6C1", "world", position,
                    NpcSeat.Facing.NORTH, "standing", "");
            throw new AssertionError("Invalid skin username accepted");
        } catch (IllegalArgumentException expected) {}
    }

    private static void checkDialogueLook(NpcEdits.Hit hit, Map<String, JsonObject> pages, NpcEdits.Book book,
                                          NpcEdits.Draft draft, NpcEdits.Point seat) {
        var editedPages = new LinkedHashMap<String, JsonObject>();
        pages.forEach((id, page) -> editedPages.put(id, page.deepCopy()));
        var originalLook = draft.target().instance().data().get("activity");
        var southSeat = NpcSeat.Surface.SLAB.position(seat, NpcSeat.Facing.SOUTH);
        require(draft.lookMode() == NpcEdits.LookMode.NORMAL, "Imported Look Close should be eligible for the toggle");
        var on = book.save(draft, draft.pose(), southSeat, NpcSeat.Facing.SOUTH, NpcEdits.LookMode.DIALOGUE,
                draft.random(), draft.lines());
        var entries = new HashMap<String, JsonObject>();
        on.changes().forEach(change -> entries.put(change.entry().get("id").getAsString(), change.entry()));
        var wrapper = only(entries, "in_dialogue_activity");
        var idle = only(entries, "look_at_pitch_yaw_activity");
        require(wrapper.get("talkingActivity").equals(originalLook) && wrapper.get("idleActivity").equals(idle.get("id"))
                && wrapper.get("dialogueIdleDuration").getAsInt() == 0 && !wrapper.get("headMovement").getAsBoolean(),
                "Toggle should track real dialogue and return to a fixed angle");
        require(idle.get("yaw").getAsDouble() == 0 && idle.get("pitch").getAsDouble() == 0,
                "Idle facing must match the selected seat");
        apply(editedPages, on.changes());
        var liveBook = new NpcEdits.Book(editedPages);
        var active = liveBook.draft(liveBook.find(hit));
        require(active.lookMode() == NpcEdits.LookMode.DIALOGUE, "Toggle should still be on after reopening the editor");
        var westSeat = NpcSeat.Surface.SLAB.position(seat, NpcSeat.Facing.WEST);
        var reface = liveBook.save(active, active.pose(), westSeat, NpcSeat.Facing.WEST, active.lookMode(),
                active.random(), active.lines());
        require(reface.changes().size() == 2 && reface.changes().stream().anyMatch(change ->
                change.entry().get("id").equals(idle.get("id")) && change.entry().get("yaw").getAsDouble() == 90),
                "Changing the seat direction should also change idle facing");
        var off = liveBook.save(active, active.pose(), active.position(), null, NpcEdits.LookMode.NORMAL,
                active.random(), active.lines());
        require(off.changes().size() == 1 && off.changes().getFirst().entry().get("activity").equals(originalLook),
                "Turning off dialogue-facing should restore the original activity");
    }

    private static void apply(Map<String, JsonObject> pages, List<NpcEdits.Change> changes) {
        for (var change : changes) {
            var rows = pages.get(change.page()).getAsJsonArray("entries");
            if (!change.create()) rows.asList().removeIf(e -> e.getAsJsonObject().get("id").equals(change.entry().get("id")));
            rows.add(change.entry());
        }
    }

    private static void checkEditorTabs(Map<String, JsonObject> original, String name) {
        var pages = new LinkedHashMap<String, JsonObject>();
        original.forEach((id, page) -> pages.put(id, page.deepCopy()));
        var book = new NpcEdits.Book(pages);
        var draft = book.draft(book.find(name));
        var create = NpcRoutes.create(book, draft.target());
        require(create.pages().size() == 1 && create.changes().size() == 1
                && create.changes().getFirst().entry().get("artifactId").getAsString().startsWith("npc_tools_route_"),
                "A new road network should stage a static page and a dedicated artifact");
        applyPlan(pages, create);
        book = new NpcEdits.Book(pages);
        draft = book.draft(book.find(name));
        var patrol = new NpcRoutes.Route(NpcRoutes.Mode.PATROL, create.result(), "10", true);
        var style = new NpcAppearance.Style("Station Host", "#ABCDEF", "minecraft:book", "minecraft:entity.villager.ambient");
        var shown = new NpcVisibility.Rule(NpcVisibility.Mode.DIFFERS, draft.extras().facts().getFirst().id(), "1");
        var choices = new NpcDialogueOptions.Settings(true, "Welcome!", "Take a disc | Here you go!\nAsk about music | It is jazz.\nLeave",
                "minecraft:music_disc_cat", "1", "You already have a disc.");
        var edits = new NpcExtras.Patch(new NpcAppearance.Edit(style, "Example"), choices, patrol, shown);
        var skin = NpcPlan.obj("texture", "example-texture", "signature", "example-signature");
        var stage = book.save(draft, draft.pose(), draft.position(), null, draft.lookMode(), draft.random(), draft.lines(), edits, skin);
        require(stage.pages().isEmpty(), "Reward should reuse the tools static page");
        applyPlan(pages, stage);
        book = new NpcEdits.Book(pages);
        draft = book.draft(book.find("Station Host"));
        require(draft.extras().appearance().equals(style) && draft.target().definition().data().get("skin").equals(skin),
                "Appearance edits did not round-trip");
        require(draft.extras().choices().equals(choices) && draft.extras().visibility().equals(shown) && draft.extras().route().equals(patrol),
                "Choices, route, or conditional visibility did not round-trip");
        var option = only(entryData(stage), "option");
        require(option.getAsJsonArray("options").get(2).getAsJsonObject().getAsJsonArray("triggers").isEmpty(),
                "A choice with no reply should close the dialogue");
        var trigger = option.getAsJsonArray("options").get(0).getAsJsonObject().getAsJsonArray("triggers");
        var first = book.entries.get(trigger.get(0).getAsString()).data();
        var repeat = book.entries.get(trigger.get(1).getAsString()).data();
        var reward = only(entryData(stage), "give_item");
        var claimed = only(entryData(stage), "permanent_fact");
        require(first.getAsJsonArray("criteria").get(0).getAsJsonObject().get("value").getAsInt() == 0
                && repeat.getAsJsonArray("criteria").get(0).getAsJsonObject().get("value").getAsInt() == 1
                && reward.getAsJsonArray("modifiers").get(0).getAsJsonObject().get("fact").equals(claimed.get("id")),
                "Reward claim and repeat dialogue must use the same fact");
        var routeActivity = book.entries.get(NpcEdits.text(draft.target().instance().data(), "activity"));
        require(routeActivity.kind().equals("in_dialogue_activity") &&
                book.entries.get(NpcEdits.text(routeActivity.data(), "idleActivity")).kind().equals("patrol_activity"),
                "A paused patrol should resume its walking child when dialogue ends");

        var wander = new NpcRoutes.Route(NpcRoutes.Mode.WANDER, patrol.network(), "12", false);
        var noChoices = new NpcDialogueOptions.Settings(true, "", "", "", "1", "");
        var allPlayers = new NpcVisibility.Rule(NpcVisibility.Mode.EVERYONE, "", "1");
        var reset = book.save(draft, draft.pose(), draft.position(), null, draft.lookMode(), draft.random(), draft.lines(),
                new NpcExtras.Patch(null, noChoices, wander, allPlayers), null);
        applyPlan(pages, reset);
        book = new NpcEdits.Book(pages);
        draft = book.draft(book.find("Station Host"));
        require(draft.extras().route().mode() == NpcRoutes.Mode.WANDER && !draft.extras().route().pause()
                && draft.extras().visibility().mode() == NpcVisibility.Mode.EVERYONE && draft.dialogue() != null,
                "Switching route mode and restoring dialogue and visibility should be reversible");
        var stop = book.save(draft, draft.pose(), draft.position(), null, draft.lookMode(), draft.random(), draft.lines(),
                new NpcExtras.Patch(null, null, new NpcRoutes.Route(NpcRoutes.Mode.STAY, "", "10", true), null), null);
        applyPlan(pages, stop);
        book = new NpcEdits.Book(pages);
        draft = book.draft(book.find("Station Host"));
        require(draft.extras().route().mode() == NpcRoutes.Mode.STAY && draft.lookMode() == NpcEdits.LookMode.NORMAL,
                "Stopping movement should restore the prior looking activity");
        var sequence = pages.values().stream().filter(page -> page.get("type").getAsString().equals("sequence")).findFirst().orElseThrow();
        sequence.getAsJsonArray("entries").asList().removeIf(row -> row.getAsJsonObject().get("type").getAsString().equals("entity_interact_event"));
        book = new NpcEdits.Book(pages);
        draft = book.draft(book.find("Station Host"));
        var newDialogue = new NpcDialogueOptions.Settings(true, "Welcome!", "Say hello | Hello!", "", "1", "");
        var add = book.save(draft, draft.pose(), draft.position(), null, draft.lookMode(), draft.random(), draft.lines(),
                new NpcExtras.Patch(null, newDialogue, null, null), null);
        require(add.pages().size() == 1 && only(entryData(add), "entity_interact_event").get("interactionType").getAsString().equals("RIGHT_CLICK"),
                "An NPC with no dialogue needs its own right-click event");
    }

    private static Map<String, JsonObject> entryData(NpcEdits.Plan<?> plan) {
        var result = new HashMap<String, JsonObject>();
        plan.changes().forEach(change -> result.put(change.entry().get("id").getAsString(), change.entry()));
        return result;
    }

    private static void applyPlan(Map<String, JsonObject> pages, NpcEdits.Plan<?> plan) {
        plan.pages().forEach(page -> pages.put(page.get("id").getAsString(), page.deepCopy()));
        apply(pages, plan.changes());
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
