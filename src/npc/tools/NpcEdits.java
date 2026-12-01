package npc.tools;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class NpcEdits {
    private static final Set<String> INSTANCES = Set.of("npc_instance", "player_instance",
            "individual_advanced_entity_instance", "shared_advanced_entity_instance", "group_advanced_entity_instance");
    private static final Set<String> POSES = Set.of("STANDING", "SITTING", "CROUCHING");

    record Entry(String page, JsonObject data) {
        String id() { return text(data, "id"); }
        String kind() { return type(data); }
    }
    record Point(double x, double y, double z) {
        static Point parse(String x, String y, String z) {
            return new Point(axis(x, "X", 30_000_000), axis(y, "Y", 2048), axis(z, "Z", 30_000_000));
        }

        private static double axis(String input, String label, double limit) {
            try {
                double value = Double.parseDouble(input.strip());
                if (Double.isFinite(value) && Math.abs(value) <= limit) return value;
            } catch (NumberFormatException ignored) {}
            throw new IllegalArgumentException(label + " must be a number between " + -limit + " and " + limit + ".");
        }
    }
    record Hit(UUID viewer, UUID entity, String dimension, Point position) {}
    record Target(Entry instance, Entry definition, String name) {}
    record Draft(Target target, String pose, Point position, Dialogue dialogue, List<String> lines) {
        boolean random() { return dialogue != null && dialogue.random(); }
    }
    record Dialogue(Entry event, Entry gate, List<Entry> lines, String tail) {
        boolean random() { return gate != null; }
    }
    record Change(String page, boolean create, JsonObject entry) {}
    record Plan<T>(T result, List<Change> changes) {
        static <T> Plan<T> read(T result) { return new Plan<>(result, List.of()); }
    }

    static final class Book {
        private final Map<String, Entry> entries = new LinkedHashMap<>();

        Book(Map<String, JsonObject> pages) {
            pages.forEach((id, page) -> elements(page, "entries").forEach(e -> {
                if (e.isJsonObject()) {
                    var entry = new Entry(id, e.getAsJsonObject());
                    if (!entry.id().isEmpty()) entries.put(entry.id(), entry);
                }
            }));
        }

        Target find(Hit hit) {
            var matches = new ArrayList<Target>();
            for (Entry e : entries.values()) {
                if (!INSTANCES.contains(e.kind())) continue;
                Entry def = entries.get(text(e.data(), "definition"));
                if (def == null || !Set.of("npc_definition", "player_definition").contains(def.kind())
                        || !claimsProfile(hit, def.id())) continue;
                String name = text(def.data(), "displayName").replaceAll("<[^>]*>", "").strip();
                matches.add(new Target(e, def, name.isBlank() ? text(def.data(), "name") : name));
            }
            if (matches.size() == 1) return matches.getFirst();
            if (matches.size() > 1) {
                var near = matches.stream().filter(t -> nearPosition(t.instance(), hit)).toList();
                if (near.size() == 1) return near.getFirst();
                throw new IllegalArgumentException("Several NPC instances share this definition. Use the Typewriter editor for this NPC.");
            }
            throw new IllegalArgumentException("The clicked NPC could not be matched to an instance in this Typewriter session.");
        }

        private boolean nearPosition(Entry instance, Hit hit) {
            JsonElement p = instance.data().get("spawnLocation");
            if (p == null || !p.isJsonObject()) return false;
            var position = p.getAsJsonObject();
            String world = text(position, "world");
            String key = hit.dimension();
            boolean matches = world.equals(key) || switch (key) {
                case "minecraft:overworld" -> world.equals("world");
                case "minecraft:the_nether" -> world.equals("world_nether");
                case "minecraft:the_end" -> world.equals("world_the_end");
                default -> false;
            };
            if (!matches) return false;
            Point h = hit.position();
            return Math.abs(number(position, "x") - h.x()) < 0.65
                    && Math.abs(number(position, "y") - h.y()) < 1.1
                    && Math.abs(number(position, "z") - h.z()) < 0.65;
        }

        Draft draft(Target target) {
            Dialogue dialogue = dialogue(target);
            Point position = spawnPoint(target.instance());
            List<String> lines = dialogue == null ? List.of()
                    : dialogue.lines().stream().map(line -> text(line.data(), "text")).toList();
            if (lines.stream().anyMatch(line -> line.isBlank() || line.length() > 300 || line.contains("\n") || line.contains("\r")))
                return new Draft(target, pose(target), position, null, List.of());
            return new Draft(target, pose(target), position, dialogue, lines);
        }

        Plan<Target> move(Target selected, Point position) {
            Target current = current(selected);
            Entry instance = current.instance();
            String activityId = text(instance.data(), "activity");
            Entry activity = entries.get(activityId);
            if (!activityId.isEmpty() && (activity == null || !Set.of(
                    "look_close_activity", "random_look_activity", "look_at_pitch_yaw_activity",
                    "look_at_block_activity", "spin_activity").contains(activity.kind())))
                throw new IllegalArgumentException("This NPC has a movement activity. Change its path or fixed position in Typewriter.");
            var edits = new Changes();
            setPose(current, "STANDING", edits);
            setPosition(instance, position, edits);
            return new Plan<>(current, edits.list());
        }

        private static Point spawnPoint(Entry instance) {
            JsonElement data = instance.data().get("spawnLocation");
            if (data == null || !data.isJsonObject()) return null;
            var position = data.getAsJsonObject();
            if (text(position, "world").isEmpty() || position.has("_kind")) return null;
            var point = new Point(number(position, "x"), number(position, "y"), number(position, "z"));
            return Double.isFinite(point.x()) && Double.isFinite(point.y()) && Double.isFinite(point.z()) ? point : null;
        }

        private static void setPosition(Entry instance, Point position, Changes edits) {
            if (spawnPoint(instance) == null)
                throw new IllegalArgumentException("This NPC has no fixed spawn position. Edit it in Typewriter.");
            JsonObject next = edits.copy(instance);
            var xyz = next.getAsJsonObject("spawnLocation");
            xyz.addProperty("x", position.x());
            xyz.addProperty("y", position.y());
            xyz.addProperty("z", position.z());
            edits.update(instance, next);
        }

        Plan<Draft> save(Draft opened, String pose, Point position, boolean random, List<String> lines) {
            Target current = current(opened.target());
            Draft latest = draft(current);
            if (!sameDialogue(opened.dialogue(), latest.dialogue()) || !opened.pose().equals(latest.pose()))
                throw new IllegalArgumentException("This NPC changed in Typewriter. Reopen the NPC menu before saving.");
            if (!opened.pose().equals(pose) && !POSES.contains(pose))
                throw new IllegalArgumentException("Choose a supported pose.");
            var edits = new Changes();
            if (!opened.pose().equals(pose)) setPose(current, pose, edits);
            if (position != null && !position.equals(opened.position())) setPosition(current.instance(), position, edits);
            if (opened.dialogue() != null && (!opened.lines().equals(lines) || opened.random() != random)) {
                if (lines.isEmpty() || lines.size() > 12 || lines.stream().anyMatch(s ->
                        s.isBlank() || s.length() > 300 || s.codePoints().anyMatch(Character::isISOControl))) {
                    throw new IllegalArgumentException("Use 1 to 12 nonempty voice lines, up to 300 characters each.");
                }
                setDialogue(opened.dialogue(), current, random, lines, edits);
            }
            return new Plan<>(latest, edits.list());
        }

        private Target current(Target selected) {
            Entry instance = entries.get(selected.instance().id());
            Entry definition = entries.get(selected.definition().id());
            if (!selected.instance().equals(instance) || !selected.definition().equals(definition))
                throw new IllegalArgumentException("This NPC changed in Typewriter. Select it again.");
            return new Target(instance, definition, selected.name());
        }

        private String pose(Target target) {
            for (Entry owner : List.of(target.instance(), target.definition())) {
                String best = "";
                int priority = Integer.MIN_VALUE;
                for (String ref : refs(owner.data(), "data")) {
                    Entry e = entries.get(ref);
                    if (e == null || !e.kind().equals("pose_data")) continue;
                    var override = e.data().get("priorityOverride");
                    int rank = 0;
                    if (override != null && override.isJsonObject()) {
                        var opt = override.getAsJsonObject();
                        if (opt.has("enabled") && opt.get("enabled").getAsBoolean() && opt.has("value"))
                            rank = opt.get("value").getAsInt();
                    }
                    if (rank >= priority) {
                        best = text(e.data(), "pose");
                        priority = rank;
                    }
                }
                if (!best.isEmpty()) return best;
            }
            return "STANDING";
        }

        private void setPose(Target target, String pose, Changes edits) {
            if (pose(target).equals(pose)) return;
            boolean simple = Set.of("npc_instance", "player_instance").contains(target.instance().kind());
            Entry owner = simple ? target.instance() : target.definition();
            if (!simple && entries.values().stream().filter(e -> INSTANCES.contains(e.kind())
                    && text(e.data(), "definition").equals(owner.id())).count() != 1)
                throw new IllegalArgumentException("This NPC shares its definition with another instance. Edit its pose in Typewriter.");
            String id = key(owner.id(), "pose");
            var newPose = entry(id, "npc_tool_pose_" + id, "pose_data",
                    NpcPlan.obj("pose", pose, "priorityOverride", NpcPlan.obj("enabled", true, "value", 1000000)));
            putHelper(owner.page(), newPose, edits);
            JsonObject next = edits.copy(owner);
            JsonArray data = new JsonArray();
            for (String ref : refs(next, "data")) {
                Entry original = entries.get(ref);
                if (!ref.equals(id) && (original == null || !original.kind().equals("pose_data"))) data.add(ref);
            }
            data.add(id);
            next.add("data", data);
            edits.update(owner, next);
        }

        private Dialogue dialogue(Target target) {
            List<Entry> events = entries.values().stream().filter(e -> e.kind().equals("entity_interact_event")
                    && text(e.data(), "definition").equals(target.definition().id())).toList();
            if (events.size() != 1) return null;
            Entry event = events.getFirst();
            var start = refs(event.data(), "triggers");
            if (start.size() != 1) return null;
            Entry next = entries.get(start.getFirst());
            if (next == null) return null;
            var lines = new ArrayList<Entry>();
            String tail = "";
            Entry gate = null;
            if (next.kind().equals("random_trigger")) {
                gate = next;
                if (!plainNode(gate) || (gate.data().has("amount") && number(gate.data(), "amount") != 1)) return null;
                for (String ref : refs(gate.data(), "triggers")) {
                    Entry line = entries.get(ref);
                    if (!lineFor(line, target) || lines.contains(line)) return null;
                    var follow = refs(line.data(), "triggers");
                    if (follow.size() > 1) return null;
                    String end = follow.isEmpty() ? "" : follow.getFirst();
                    if (lines.isEmpty()) tail = end;
                    else if (!tail.equals(end)) return null;
                    lines.add(line);
                }
                if (lines.stream().allMatch(l -> text(l.data(), "name").matches(".*_line_\\d{1,2}")))
                    lines.sort(Comparator.comparingInt(l -> Integer.parseInt(text(l.data(), "name").replaceFirst(".*_line_", ""))));
            } else {
                while (lineFor(next, target)) {
                    if (lines.contains(next) || lines.size() >= 12) return null;
                    lines.add(next);
                    var follow = refs(next.data(), "triggers");
                    if (follow.size() > 1) return null;
                    tail = follow.isEmpty() ? "" : follow.getFirst();
                    next = entries.get(tail);
                }
                if (next != null && next.kind().equals("spoken")) return null;
            }
            if (lines.isEmpty() || lines.size() > 12) return null;
            if (!tail.isEmpty() && (entries.get(tail) == null || !entries.get(tail).kind().equals("console_run_command")))
                return null;
            var editable = new HashSet<String>();
            lines.forEach(line -> editable.add(line.id()));
            if (gate != null) editable.add(gate.id());
            for (Entry e : entries.values()) {
                if (editable.contains(e.id()) || event.id().equals(e.id())) continue;
                if (!Collections.disjoint(refs(e.data(), "triggers"), editable)) return null;
                for (var option : elements(e.data(), "options"))
                    if (option.isJsonObject() && !Collections.disjoint(refs(option.getAsJsonObject(), "triggers"), editable))
                        return null;
            }
            return new Dialogue(event, gate, List.copyOf(lines), tail);
        }

        private boolean lineFor(Entry entry, Target target) {
            if (entry == null || !entry.kind().equals("spoken") || !plainNode(entry)
                    || !text(entry.data(), "speaker").equals(target.definition().id())) return false;
            JsonElement content = entry.data().get("text");
            return content != null && content.isJsonPrimitive() && content.getAsJsonPrimitive().isString();
        }

        private void setDialogue(Dialogue d, Target target, boolean random, List<String> lines, Changes edits) {
            var ids = new ArrayList<String>();
            for (int i=0; i<lines.size(); i++) {
                ids.add(i < d.lines().size() ? d.lines().get(i).id() : key(d.event().id(), "line_" + i));
            }
            for (int i=0; i<lines.size(); i++) {
                String id = ids.get(i);
                String next = random || i == ids.size()-1 ? d.tail() : ids.get(i+1);
                JsonArray triggers = next.isEmpty() ? NpcPlan.arr() : NpcPlan.arr(next);
                if (i < d.lines().size()) {
                    Entry line = d.lines().get(i);
                    JsonObject nextLine = line.data().deepCopy();
                    nextLine.addProperty("text", lines.get(i));
                    nextLine.add("triggers", triggers);
                    edits.update(line, nextLine);
                } else {
                    var line = entry(id, "npc_tool_line_" + id, "spoken", NpcPlan.obj(
                            "text", lines.get(i), "duration", Math.max(800, Math.min(4200, lines.get(i).length()*32)),
                            "speaker", target.definition().id(), "criteria", NpcPlan.arr(), "modifiers", NpcPlan.arr(),
                            "triggers", triggers));
                    putHelper(d.event().page(), line, edits);
                }
            }
            String first = ids.getFirst();
            if (random) {
                JsonArray triggers = NpcPlan.arr(ids.toArray());
                if (d.gate() == null) {
                    first = key(d.event().id(), "random");
                    var gate = entry(first, "npc_tool_random_" + first, "random_trigger",
                            NpcPlan.obj("amount", 1, "criteria", NpcPlan.arr(), "modifiers", NpcPlan.arr(), "triggers", triggers));
                    putHelper(d.event().page(), gate, edits);
                } else {
                    first = d.gate().id();
                    var gate = d.gate().data().deepCopy();
                    gate.add("triggers", triggers);
                    edits.update(d.gate(), gate);
                }
            } else if (d.gate() != null) {
                var gate = d.gate().data().deepCopy();
                gate.add("triggers", NpcPlan.arr());
                edits.update(d.gate(), gate);
            }
            var event = d.event().data().deepCopy();
            event.add("triggers", NpcPlan.arr(first));
            edits.update(d.event(), event);
        }

        private void putHelper(String page, JsonObject next, Changes edits) {
            String id = text(next, "id");
            Entry existing = entries.get(id);
            if (existing == null) edits.create(page, next);
            else if (existing.page().equals(page) && existing.kind().equals(type(next))
                    && text(existing.data(), "name").equals(text(next, "name"))) edits.update(existing, next);
            else throw new IllegalArgumentException("A helper entry ID conflicts with a Typewriter entry.");
        }
    }

    private static boolean claimsProfile(Hit hit, String def) {
        for (int i=0; i<64; i++) {
            String key = "typewriter:npc:" + hit.viewer() + ":" + def + ":" + i;
            if (UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).equals(hit.entity())) return true;
        }
        return false;
    }

    private static boolean plainNode(Entry e) {
        return elements(e.data(),"criteria").isEmpty() && elements(e.data(),"modifiers").isEmpty();
    }

    private static boolean sameDialogue(Dialogue a, Dialogue b) {
        return Objects.equals(a,b);
    }

    private static JsonObject entry(String id, String name, String kind, JsonObject fields) {
        fields.addProperty("id", id);
        fields.addProperty("name", name);
        fields.addProperty("type", kind);
        fields.addProperty("blueprintId", kind);
        return fields;
    }
    private static String key(String id, String suffix) {
        return UUID.nameUUIDFromBytes(("npc-tools:" + id + ":" + suffix).getBytes(StandardCharsets.UTF_8))
                .toString().replace("-", "").substring(0,15);
    }
    private static List<String> refs(JsonObject source, String field) {
        var list = new ArrayList<String>();
        for (var v : elements(source,field)) if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) list.add(v.getAsString());
        return list;
    }
    private static JsonArray elements(JsonObject source, String field) {
        var value = source.get(field);
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : new JsonArray();
    }
    private static String text(JsonObject source, String field) {
        var value = source.get(field);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : "";
    }
    private static double number(JsonObject source, String field) {
        var v = source.get(field);
        return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() ? v.getAsDouble() : Double.NaN;
    }
    private static String type(JsonObject json) {
        String id = text(json,"blueprintId");
        return id.isEmpty() ? text(json,"type") : id;
    }

    private static final class Changes {
        private final Map<String, Change> items = new LinkedHashMap<>();
        JsonObject copy(Entry entry) {
            var prior = items.get(entry.id());
            return (prior == null ? entry.data() : prior.entry()).deepCopy();
        }
        void update(Entry old, JsonObject next) {
            if (!old.data().equals(next)) items.put(old.id(), new Change(old.page(), false, next));
        }
        void create(String page, JsonObject next) {
            items.put(text(next, "id"), new Change(page, true, next));
        }
        List<Change> list() { return List.copyOf(items.values()); }
    }
}
