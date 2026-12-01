package npc.tools;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.class_2561;
import net.minecraft.class_2960;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_4185;
import net.minecraft.class_437;
import net.minecraft.class_638;
import net.minecraft.class_7529;
import net.minecraft.class_7923;

final class NpcEditScreen extends class_437 {
    private enum Tab { Position, Movement, Dialogue, Style, Visibility }
    private enum DialogueTab { Lines, Choices, Reward }
    private record Label(String text, int x, int y, int width) {}

    private final NpcEdits.Draft draft;
    private final class_638 world;
    private final class_437 previous;
    private final String[] coordinates;
    private final List<NpcEdits.Entry> networks;
    private final List<Label> labels = new ArrayList<>();
    private String[] seatCoordinates;
    private NpcSeat.Surface surface = NpcSeat.Surface.EXACT;
    private NpcSeat.Facing facing;
    private NpcEdits.LookMode look;
    private String pose, voice;
    private boolean random;

    private Tab tab = Tab.Position;
    private DialogueTab dialogueTab = DialogueTab.Lines;
    private NpcRoutes.Mode routeMode;
    private String roadNetwork, radius;
    private boolean pause;
    private String prompt, choices, reward, rewardChoice, repeat;
    private String name, color, item, sound, skin = "";
    private NpcVisibility.Mode visibility;
    private String fact, factValue;
    private String status = "";
    private boolean waiting;
    private int top, height, width, left, body;

    NpcEditScreen(NpcEdits.Draft draft, class_638 world) {
        this(draft, world, null);
    }

    NpcEditScreen(NpcEdits.Draft draft, class_638 world, class_437 previous) {
        super(class_2561.method_43470("Edit " + draft.target().name()));
        this.draft = draft;
        this.world = world;
        this.previous = previous;
        pose = draft.pose();
        facing = draft.facing();
        look = draft.lookMode();
        random = draft.random();
        voice = String.join("\n", draft.lines());
        var position = draft.position();
        coordinates = position == null ? null : new String[] {
                Double.toString(position.x()), Double.toString(position.y()), Double.toString(position.z())
        };
        var settings = draft.extras();
        networks = new ArrayList<>(settings.networks());
        var route = settings.route();
        routeMode = route.mode();
        roadNetwork = route.network();
        radius = route.radius();
        pause = route.pause();
        var branch = settings.choices();
        prompt = branch.prompt();
        choices = branch.lines();
        reward = branch.reward();
        rewardChoice = branch.rewardChoice();
        repeat = branch.repeat();
        if (!choices.isBlank()) dialogueTab = DialogueTab.Choices;
        var style = settings.appearance();
        name = style.name();
        color = style.color();
        item = style.item();
        sound = style.sound();
        var rule = settings.visibility();
        visibility = rule.mode();
        fact = rule.fact();
        factValue = rule.value();
    }

    @Override protected void method_25426() {
        width = Math.min(428, field_22789 - 24);
        height = Math.min(244, field_22790 - 10);
        left = (field_22789 - width) / 2;
        top = (field_22790 - height) / 2;
        body = top + 52;
        labels.clear();
        var tabs = Tab.values();
        int tabWidth = (width - 4 * tabs.length) / (tabs.length + 1);
        for (var value : tabs) {
            button(value.name(), left + value.ordinal() * (tabWidth + 4), top + 24, tabWidth, value != tab, () -> {
                tab = value;
                method_48640();
            });
        }
        button("New NPC", left + tabs.length * (tabWidth + 4), top + 24, tabWidth, true,
                () -> NpcCreateScreen.open(field_22787, this, null));
        switch (tab) {
            case Position -> position();
            case Movement -> movement();
            case Dialogue -> dialogue();
            case Style -> style();
            case Visibility -> visibility();
        }
        pair("Stage changes", "Cancel", top + height - 23, this::save, this::method_25419);
    }

    private void position() {
        String poseName = pose.substring(0, 1) + pose.substring(1).toLowerCase(Locale.ROOT);
        button("Pose: " + poseName, left, body, half(), true, () -> {
            pose = switch (pose) {
                case "STANDING" -> "SITTING";
                case "SITTING" -> "CROUCHING";
                default -> "STANDING";
            };
            method_48640();
        });
        if (look != NpcEdits.LookMode.UNAVAILABLE) {
            button(look == NpcEdits.LookMode.DIALOGUE ? "Look only while talking: On" : "Look only while talking: Off",
                    left + half() + 6, body, half(), true, () -> {
                        look = look == NpcEdits.LookMode.DIALOGUE ? NpcEdits.LookMode.NORMAL : NpcEdits.LookMode.DIALOGUE;
                        method_48640();
                    });
        }
        if (coordinates == null) {
            label("This NPC has no fixed spawn position.", left, body + 32, width);
            return;
        }
        int coordRow = body + 30;
        if (pose.equals("SITTING")) {
            button("Seat: " + surface.label(), left, body + 26, half(), true, () -> {
                if (seatCoordinates == null) {
                    try {
                        var point = readPoint(coordinates);
                        seatCoordinates = new String[] {block(Math.floor(point.x())), block(Math.ceil(point.y()) - 1), block(Math.floor(point.z()))};
                    } catch (IllegalArgumentException e) {
                        notice(e.getMessage());
                        return;
                    }
                }
                surface = surface.next();
                status = "";
                method_48640();
            });
            button("Facing: " + facing.label(), left + half() + 6, body + 26, half(), seatPreset(), () -> {
                facing = facing.next();
                method_48640();
            });
            coordRow += 25;
        }
        label(seatPreset() ? "Seat block coordinates" : "Spawn coordinates", left, coordRow, width);
        String[] values = seatPreset() ? seatCoordinates : coordinates;
        int axis = (width - 12) / 3;
        for (int i = 0; i < 3; i++) {
            int index = i;
            field(String.valueOf("XYZ".charAt(i)), values[i], left + i * (axis + 6), coordRow + 14, axis,
                    32, value -> values[index] = value);
        }
    }

    private void movement() {
        if (routeMode == NpcRoutes.Mode.CUSTOM) {
            label("This NPC uses a custom activity in Typewriter.", left, body, width);
            return;
        }
        String mode = switch (routeMode) {
            case PATROL -> "Patrol";
            case WANDER -> "Wander";
            default -> "Stay put";
        };
        button("Movement: " + mode, left, body, half(), true, () -> {
            routeMode = NpcRoutes.Mode.values()[(routeMode.ordinal() + 1) % 3];
            if (roadNetwork.isEmpty() && !networks.isEmpty()) roadNetwork = networks.getFirst().id();
            method_48640();
        });
        button("Pause for dialogue: " + (pause ? "On" : "Off"), left + half() + 6, body, half(), routeMode != NpcRoutes.Mode.STAY, () -> {
            pause = !pause;
            method_48640();
        });
        var selected = networks.stream().filter(n -> n.id().equals(roadNetwork)).findFirst().orElse(null);
        String network = selected == null ? "Choose road network" : NpcEdits.text(selected.data(), "name");
        if (selected != null && selected.id().equals(NpcRoutes.id(draft.target().instance(), "network"))) network = "This NPC’s road network";
        button(network, left, body + 25, width, !networks.isEmpty(), this::nextNetwork);
        pair("New road network", "Edit roads and exclusions", body + 50, this::createRoadNetwork,
                () -> openRoadEditor(selected, false), true, selected != null);
        if (routeMode == NpcRoutes.Mode.PATROL) {
            var original = draft.extras().route();
            boolean saved = original.mode() == NpcRoutes.Mode.PATROL && original.network().equals(roadNetwork);
            button("Pick patrol stops", left, body + 75, half(), saved, () -> {
                var instance = draft.target().instance();
                var entry = new NpcEdits.Entry(instance.page(), NpcPlan.obj("id", NpcRoutes.id(instance, "patrol")));
                openRoadEditor(entry, true);
            });
            label(saved ? "Click the road markers in the order the NPC should visit them."
                    : "Stage and publish Patrol to unlock the stop picker.", left, body + 102, width);
        } else if (routeMode == NpcRoutes.Mode.WANDER) {
            field("Wander search range (blocks)", radius, left, body + 76, half(), 12, value -> radius = value);
            label("Wander picks reachable stops from the road network.", left, body + 112, width);
        }
    }

    private void nextNetwork() {
        int index = 0;
        while (index < networks.size() && !networks.get(index).id().equals(roadNetwork)) index++;
        roadNetwork = networks.get(index == networks.size() ? 0 : (index + 1) % networks.size()).id();
        method_48640();
    }

    private void createRoadNetwork() {
        if (waiting) return;
        var target = draft.target();
        String own = NpcRoutes.id(target.instance(), "network");
        if (networks.stream().anyMatch(n -> n.id().equals(own))) {
            roadNetwork = own;
            method_48640();
            return;
        }
        waiting = true;
        NpcClient.runTool(field_22787, "Staging road network", target.name() + " road network",
                book -> NpcRoutes.create(book, target), result -> {
                    if (networks.stream().noneMatch(n -> n.id().equals(result))) {
                        var page = NpcEdits.key("npc-tools", "static_page");
                        networks.add(new NpcEdits.Entry(page, NpcPlan.obj("id", result, "name", "This NPC’s road network")));
                    }
                    roadNetwork = result;
                    status = "Publish the new network before editing its roads.";
                    if (field_22787.field_1755 == this) method_48640();
                }, this::finished);
    }

    private void openRoadEditor(NpcEdits.Entry entry, boolean nodes) {
        if (entry == null || waiting) return;
        var changes = patch();
        if (changes.appearance() != null || changes.choices() != null || changes.visibility() != null
                || (changes.route() != null && (routeMode != NpcRoutes.Mode.STAY || draft.extras().route().mode() != NpcRoutes.Mode.STAY))
                || coordinatesChanged() || !pose.equals(draft.pose()) || look != draft.lookMode()
                || random != draft.random() || !voice.equals(String.join("\n", draft.lines()))) {
            notice("Stage or cancel your current edits before opening the route editor.");
            return;
        }
        waiting = true;
        NpcClient.openRouteEditor(field_22787, this, new NpcRoutes.Content(entry, nodes), message -> {
            waiting = false;
            status = message;
        });
    }

    private void dialogue() {
        boolean canChoose = draft.extras().choices().available();
        int part = (width - 12) / 3;
        for (var item : DialogueTab.values()) {
            button(item.name(), left + item.ordinal() * (part + 6), body, part,
                    item != dialogueTab && (item == DialogueTab.Lines || canChoose), () -> {
                        dialogueTab = item;
                        method_48640();
                    });
        }
        int start = body + 26;
        switch (dialogueTab) {
            case Lines -> {
                if (draft.dialogue() == null) {
                    label(canChoose ? "Set up or edit dialogue under Choices." : "This NPC uses custom dialogue in Typewriter.", left, start, width);
                    return;
                }
                button(random ? "Voice lines: Random" : "Voice lines: In order", left, start, width, true, () -> {
                    random = !random;
                    method_48640();
                });
                label("One voice line per row", left, start + 25, width);
                area(voice, start + 37, footer() - start - 43, 3612, "Voice lines", value -> voice = value);
            }
            case Choices -> {
                field("Question or greeting", prompt, left, start, width, 300, value -> prompt = value);
                label("Choice | Reply (one per row)", left, start + 33, width);
                area(choices, start + 45, footer() - start - 51, 2300, "Dialogue choices", value -> choices = value);
            }
            case Reward -> {
                field("One-time reward (item ID or disc:Name)", reward, left, start, width, 96, value -> reward = value);
                field("Choice number", rewardChoice, left, start + 33, half(), 2, value -> rewardChoice = value);
                field("Reply after claiming", repeat, left, start + 66, width, 300, value -> repeat = value);
            }
        }
    }

    private void style() {
        field("Name", name, left, body, half(), 48, value -> name = value);
        field("Name color (#RRGGBB)", color, left + half() + 6, body, half(), 7, value -> color = value);
        field("New skin (Minecraft username)", skin, left, body + 34, width, 16, value -> skin = value);
        field("Held item (e.g. minecraft:book)", item, left, body + 68, width, 96, value -> item = value);
        field("Voice sound (e.g. minecraft:entity.villager.ambient)", sound, left, body + 102, width, 120, value -> sound = value);
    }

    private void visibility() {
        if (visibility == NpcVisibility.Mode.CUSTOM) {
            label("This NPC already uses a custom audience in Typewriter.", left, body, width);
            return;
        }
        String caption = switch (visibility) {
            case EQUALS -> "Show when fact equals value";
            case DIFFERS -> "Show when fact differs from value";
            default -> "Show to everyone";
        };
        button(caption, left, body, width, true, () -> {
            visibility = NpcVisibility.Mode.values()[(visibility.ordinal() + 1) % 3];
            method_48640();
        });
        if (visibility == NpcVisibility.Mode.EVERYONE) return;
        field("Typewriter fact name or ID", fact, left, body + 28, width, 120, value -> fact = value);
        field("Fact value", factValue, left, body + 62, half(), 12, value -> factValue = value);
        var facts = draft.extras().facts();
        button("Next available fact", left + half() + 6, body + 74, half(), !facts.isEmpty(), () -> {
            int index = -1;
            for (int i = 0; i < facts.size(); i++) if (facts.get(i).id().equals(fact)) index = i;
            fact = facts.get((index + 1) % facts.size()).id();
            method_48640();
        });
        var chosen = facts.stream().filter(f -> f.id().equals(fact)).findFirst().orElse(null);
        if (chosen != null) label(NpcEdits.text(chosen.data(), "name"), left, body + 102, width);
        label("Use F8 → Find NPC to edit an NPC hidden from you.", left, body + 119, width);
    }

    private boolean seatPreset() { return coordinates != null && pose.equals("SITTING") && surface != NpcSeat.Surface.EXACT; }
    private static String block(double value) { return Integer.toString((int) value); }
    private static NpcEdits.Point readPoint(String[] values) { return NpcEdits.Point.parse(values[0], values[1], values[2]); }

    private boolean coordinatesChanged() {
        if (seatPreset()) return true;
        try { return coordinates != null && !readPoint(coordinates).equals(draft.position()); }
        catch (IllegalArgumentException e) { return true; }
    }

    private NpcExtras.Patch patch() {
        var extras = draft.extras();
        var style = new NpcAppearance.Style(name, color, item, sound);
        var movement = new NpcRoutes.Route(routeMode, roadNetwork, radius, pause);
        var branch = new NpcDialogueOptions.Settings(extras.choices().available(), prompt, choices, reward, rewardChoice, repeat);
        var rule = new NpcVisibility.Rule(visibility, fact, factValue);
        return new NpcExtras.Patch(style.equals(extras.appearance()) && skin.isEmpty() ? null : new NpcAppearance.Edit(style, skin),
                branch.equals(extras.choices()) ? null : branch, movement.equals(extras.route()) ? null : movement,
                rule.equals(extras.visibility()) ? null : rule);
    }

    private static void validateVanillaItem(String value) {
        String input = value.strip().toLowerCase(Locale.ROOT);
        if (input.isEmpty()) return;
        var identifier = class_2960.method_12829(input);
        if (!input.matches("(?:minecraft:)?[a-z0-9_]{1,80}") || input.matches("(?:minecraft:)?air")
                || identifier == null || !class_7923.field_41178.method_10250(identifier))
            throw new IllegalArgumentException("Unknown vanilla item: " + value.strip());
    }

    private void save() {
        if (waiting) return;
        if (field_22787.field_1687 != world) {
            notice("The world changed. Reopen the NPC editor.");
            return;
        }
        NpcEdits.Point point;
        var patch = patch();
        try {
            point = coordinates == null ? null : readPoint(seatPreset() ? seatCoordinates : coordinates);
            if (seatPreset()) {
                if (point.x() != Math.floor(point.x()) || point.y() != Math.floor(point.y()) || point.z() != Math.floor(point.z()))
                    throw new IllegalArgumentException("Use whole numbers for the seat block coordinates.");
                point = surface.position(point, facing);
            }
            if (!skin.isEmpty() && !skin.matches("[A-Za-z0-9_]{1,16}")) throw new IllegalArgumentException("Enter a Minecraft username for the skin.");
            if (patch.appearance() != null && !item.equals(draft.extras().appearance().item())) validateVanillaItem(item);
            if (patch.choices() != null && !choices.isBlank() && !reward.strip().startsWith("disc:")) validateVanillaItem(reward);
        } catch (IllegalArgumentException e) {
            notice(e.getMessage());
            return;
        }
        var newPose = pose;
        var newLook = look;
        var newPoint = point;
        var newFacing = seatPreset() ? facing : null;
        var newRandom = random;
        var lines = draft.dialogue() == null ? List.<String>of() : voice.strip().lines().toList();
        waiting = true;
        status = "";
        NpcClient.runTool(field_22787, "Staging " + draft.target().name(), draft.target().name(), book -> {
            var newSkin = patch.appearance() == null || patch.appearance().username().isEmpty()
                    ? null : TypewriterLink.fetchSkin(patch.appearance().username());
            return book.save(draft, newPose, newPoint, newFacing, newLook, newRandom, lines, patch, newSkin);
        }, result -> {
            if (field_22787.field_1755 == this) method_25419();
        }, this::finished);
    }

    private void finished() {
        waiting = false;
        if (status.isEmpty()) status = NpcClient.status();
    }

    private int half() { return (width - 6) / 2; }
    private int footer() { return top + height - 39; }
    private void label(String text, int x, int y, int w) { labels.add(new Label(text, x, y, w)); }
    private void notice(String message) { status = message; }

    private void field(String label, String value, int x, int y, int w, int max, Consumer<String> changed) {
        label(label, x, y, w);
        var input = new class_342(field_22793, x, y + 12, w, 18, class_2561.method_43470(label));
        input.method_1880(max);
        input.method_1852(value);
        input.method_1863(changed);
        method_37063(input);
    }

    private void area(String value, int y, int height, int max, String label, Consumer<String> changed) {
        var box = class_7529.method_71507().method_71508(left).method_71512(y)
                .method_71509(field_22793, width, Math.max(22, height), class_2561.method_43470(label));
        box.method_44402(max);
        box.method_44400(value);
        box.method_44401(changed);
        method_37063(box);
    }

    private void pair(String a, String b, int y, Runnable first, Runnable second) { pair(a, b, y, first, second, true, true); }
    private void pair(String a, String b, int y, Runnable first, Runnable second, boolean enabledA, boolean enabledB) {
        button(a, left, y, half(), enabledA, first);
        button(b, left + half() + 6, y, half(), enabledB, second);
    }

    private void button(String title, int x, int y, int w, boolean enabled, Runnable pressed) {
        var button = class_4185.method_46430(class_2561.method_43470(title), ignored -> pressed.run())
                .method_46434(x, y, w, 20).method_46431();
        button.field_22763 = enabled;
        method_37063(button);
    }

    @Override public void method_25394(class_332 draw, int mouseX, int mouseY, float delta) {
        draw.method_27534(field_22793, class_2561.method_43470("Edit " + draft.target().name()),
                field_22789 / 2, top + 9, 0xFFFFFFFF);
        for (var label : labels) draw.method_51440(field_22793, class_2561.method_43470(label.text()),
                label.x(), label.y(), label.width(), 0xFFFFFFFF, true);
        String message = waiting ? NpcClient.status() : status;
        draw.method_51440(field_22793, class_2561.method_43470(message), left, footer(), width, 0xFFD0D0D0, true);
        super.method_25394(draw, mouseX, mouseY, delta);
    }

    @Override public void method_25419() { field_22787.method_1507(previous); }
    @Override public boolean method_25421() { return false; }
}
