package npc.tools;

import java.util.List;
import static npc.tools.NpcEdits.*;
import static npc.tools.NpcPlan.*;

final class NpcRoutes {
    static final String NETWORK = "base_road_network";
    private static final String PATROL = "patrol_activity";
    private static final String WANDER = "random_patrol_activity";
    private static final String DIALOGUE = "in_dialogue_activity";

    enum Mode { STAY, PATROL, WANDER, CUSTOM }
    record Route(Mode mode, String network, String radius, boolean pause) {}
    record Content(Entry entry, boolean nodes) {}

    static Route load(Book book, Target target) {
        var owner = target.instance();
        String activity = text(owner.data(), "activity");
        var active = book.entries.get(activity);
        boolean pause = activity.equals(id(owner, "pause"));
        if (pause && active != null) active = book.entries.get(text(active.data(), "idleActivity"));
        if (active != null && active.id().equals(id(owner, "patrol")) && active.kind().equals(PATROL))
            return new Route(Mode.PATROL, text(active.data(), "roadNetwork"), "10", pause);
        if (active != null && active.id().equals(id(owner, "wander")) && active.kind().equals(WANDER)) {
            double radius = number(active.data(), "radius");
            return new Route(Mode.WANDER, text(active.data(), "roadNetwork"), Double.isFinite(radius) ? Double.toString(radius) : "10", pause);
        }
        if (activity.isEmpty() || active != null && (active.kind().equals("look_close_activity")
                || active.kind().equals(DIALOGUE) && active.id().equals(key(owner.id(), "dialogue_look"))))
            return new Route(Mode.STAY, "", "10", true);
        return new Route(Mode.CUSTOM, "", "10", true);
    }

    static String id(Entry instance, String suffix) { return key(instance.id(), "route_" + suffix); }

    static List<Entry> networks(Book book) {
        return book.entries.values().stream().filter(e -> e.kind().equals(NETWORK)).toList();
    }

    static Plan<String> create(Book book, Target target) {
        String id = id(target.instance(), "network");
        var edits = new Changes();
        String name = "npc_tool_route_network_" + id;
        if (!book.entries.containsKey(id))
            book.putHelper(edits.staticPage(book), entry(id, name, NETWORK, obj("artifactId", "npc_tools_route_" + id)), edits);
        else if (!book.entries.get(id).kind().equals(NETWORK) || !text(book.entries.get(id).data(), "name").equals(name))
            throw new IllegalArgumentException("The road network ID is already in use.");
        return new Plan<>(id, edits.list(), edits.pages());
    }

    static void save(Book book, Target target, Route route, Changes changes) {
        var previous = load(book, target);
        if (previous.equals(route) || previous.mode() == Mode.STAY && route.mode() == Mode.STAY) return;
        if (route.mode() == Mode.CUSTOM || previous.mode() == Mode.CUSTOM)
            throw new IllegalArgumentException("This NPC uses a custom movement activity.");
        var owner = target.instance();
        var next = changes.copy(owner);
        String backup = id(owner, "previous");
        if (route.mode() == Mode.STAY) {
            var old = book.entries.get(backup);
            next.addProperty("activity", old == null ? "" : text(old.data(), "idleActivity"));
        } else {
            var network = book.entries.get(route.network());
            if (network == null || !network.kind().equals(NETWORK))
                throw new IllegalArgumentException("Choose a Typewriter road network before enabling movement.");
            if (previous.mode() == Mode.STAY)
                helper(book, owner, "previous", DIALOGUE, obj("idleActivity", text(next, "activity"),
                        "talkingActivity", "", "dialogueIdleDuration", 0, "headMovement", false), changes);
            String movement;
            if (route.mode() == Mode.PATROL) {
                var existing = book.entries.get(id(owner, "patrol"));
                var nodes = existing != null && network.id().equals(text(existing.data(), "roadNetwork"))
                        ? elements(existing.data(), "nodes").deepCopy() : arr();
                movement = helper(book, owner, "patrol", PATROL, obj("roadNetwork", network.id(), "nodes", nodes), changes);
            } else {
                double radius;
                try { radius = Double.parseDouble(route.radius().strip()); }
                catch (NumberFormatException e) { throw new IllegalArgumentException("Enter a wander range from 1 to 256 blocks."); }
                if (!Double.isFinite(radius) || radius < 1 || radius > 256)
                    throw new IllegalArgumentException("Enter a wander range from 1 to 256 blocks.");
                movement = helper(book, owner, "wander", WANDER, obj("roadNetwork", network.id(), "radius", radius), changes);
            }
            if (route.pause()) {
                String talk = helper(book, owner, "talk", "look_close_activity", obj(), changes);
                movement = helper(book, owner, "pause", DIALOGUE, obj("idleActivity", movement,
                        "talkingActivity", talk, "dialogueIdleDuration", 0, "headMovement", false), changes);
            }
            next.addProperty("activity", movement);
        }
        changes.update(owner, next);
    }

    private static String helper(Book book, Entry owner, String suffix, String type,
                                 com.google.gson.JsonObject data, Changes changes) {
        String id = id(owner, suffix);
        book.putHelper(owner.page(), entry(id, "npc_tool_route_" + suffix + "_" + id, type, data), changes);
        return id;
    }
}
