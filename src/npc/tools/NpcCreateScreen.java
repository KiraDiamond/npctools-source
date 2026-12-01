package npc.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_4185;
import net.minecraft.class_437;
import net.minecraft.class_638;

final class NpcCreateScreen extends class_437 {
    private static final String[] COLORS = {"#FFFFFF", "#FFB6C1", "#FF5555", "#FFAA00",
            "#FFFF55", "#55FF55", "#55FFFF", "#5555FF", "#FF55FF"};
    private static final String[] POSES = {"Standing", "Sitting", "Crouching"};
    private record Label(String text, int x, int y, int color) {}

    private final class_437 previous;
    private final class_638 openedWorld;
    // A retry after a partial stage must use the same Typewriter page IDs.
    private final String id = "npc_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    private final String[] coordinates;
    private final List<Label> labels = new ArrayList<>();
    private NpcSeat.Facing facing;
    private String name = "", skin = "", color = COLORS[0], world, greeting = "", status = "";
    private int pose, left, top, width, height;
    private boolean waiting;

    static void open(class_310 client, class_437 previous, NpcEdits.Point point) {
        var player = client.field_1724;
        if (player == null || client.field_1687 == null) {
            NpcClient.show(client, "Join the Minecraft server first.");
            return;
        }
        var position = point == null ? new NpcEdits.Point(player.method_23317(), player.method_23318(), player.method_23321()) : point;
        client.method_1507(new NpcCreateScreen(previous, client.field_1687, position, NpcSeat.Facing.fromYaw(player.method_36454())));
    }

    private NpcCreateScreen(class_437 previous, class_638 world, NpcEdits.Point position, NpcSeat.Facing facing) {
        super(class_2561.method_43470("New NPC"));
        this.previous = previous;
        openedWorld = world;
        this.facing = facing;
        this.world = NpcPlan.defaultWorld(world.method_27983().method_29177().toString());
        coordinates = new String[] {Double.toString(position.x()), Double.toString(position.y()), Double.toString(position.z())};
    }

    @Override protected void method_25426() {
        width = Math.min(390, field_22789 - 24);
        height = Math.min(234, field_22790 - 8);
        left = (field_22789 - width) / 2;
        top = (field_22790 - height) / 2;
        int half = (width - 6) / 2;
        int right = left + half + 6;
        labels.clear();
        button(previous instanceof NpcScreen || previous == null ? "Tools" : "Edit NPC",
                left, top + 23, half, () -> field_22787.method_1507(previous == null ? new NpcScreen() : previous));
        var selected = button("New NPC", right, top + 23, half, () -> {});
        selected.field_22763 = false;

        field("Name", name, left, top + 50, half, 48, value -> name = value);
        field("Skin username (optional)", skin, right, top + 50, half, 16, value -> skin = value);
        field("Name color (#RRGGBB)", color, left, top + 80, half - 32, 7, value -> color = value);
        var preset = button("Color", left + half - 28, top + 92, 28, this::nextColor);
        preset.method_25355(class_2561.method_43470("■").method_54663(Integer.parseInt(color.matches("#[0-9A-Fa-f]{6}") ? color.substring(1) : "FFFFFF", 16)));
        field("World", world, right, top + 80, half, 80, value -> world = value);
        int axis = (width - 12) / 3;
        for (int i = 0; i < 3; i++) {
            int index = i;
            field("Spawn " + "XYZ".charAt(i), coordinates[i], left + i * (axis + 6), top + 110, axis,
                    32, value -> coordinates[index] = value);
        }
        button("Pose: " + POSES[pose], left, top + 140, half, () -> {
            pose = (pose + 1) % POSES.length;
            method_48640();
        });
        button("Facing: " + facing.label(), right, top + 140, half, () -> {
            facing = facing.next();
            method_48640();
        });
        field("Greeting (optional)", greeting, left, top + 165, width, 300, value -> greeting = value);
        button("Stage NPC", left, top + height - 22, half, this::stage);
        button("Cancel", right, top + height - 22, half, this::method_25419);
    }

    private void nextColor() {
        int next = 0;
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i].equalsIgnoreCase(color)) next = (i + 1) % COLORS.length;
        color = COLORS[next];
        method_48640();
    }

    private void field(String label, String value, int x, int y, int w, int max, Consumer<String> changed) {
        labels.add(new Label(label, x, y, 0xFFFFFFFF));
        var input = new class_342(field_22793, x, y + 12, w, 16, class_2561.method_43470(label));
        input.method_1880(max);
        input.method_1852(value);
        input.method_1863(changed);
        method_37063(input);
    }

    private class_4185 button(String label, int x, int y, int w, Runnable action) {
        return method_37063(class_4185.method_46430(class_2561.method_43470(label), ignored -> action.run())
                .method_46434(x, y, w, 20).method_46431());
    }

    private void stage() {
        if (waiting) return;
        if (field_22787.field_1687 != openedWorld) {
            status = "The world changed. Reopen New NPC.";
            return;
        }
        try {
            var point = NpcEdits.Point.parse(coordinates[0], coordinates[1], coordinates[2]);
            if (!color.isBlank() && !color.matches("#[0-9A-Fa-f]{6}"))
                throw new IllegalArgumentException("Use a hex color such as #FFB6C1 or click the color swatch.");
            var plan = NpcPlan.create(id, name, skin, color, world, point, facing,
                    POSES[pose].toLowerCase(java.util.Locale.ROOT), greeting);
            waiting = true;
            NpcClient.stageNewNpc(field_22787, plan, success -> {
                waiting = false;
                status = NpcClient.status();
                if (success && field_22787.field_1755 == this) field_22787.method_1507(new NpcScreen());
            });
        } catch (IllegalArgumentException e) {
            waiting = false;
            status = e.getMessage();
        }
    }

    @Override public void method_25394(class_332 draw, int mouseX, int mouseY, float delta) {
        draw.method_27534(field_22793, class_2561.method_43470("New NPC"), field_22789 / 2, top + 8, 0xFFFFFFFF);
        for (var label : labels) draw.method_51433(field_22793, label.text(), label.x(), label.y(), label.color(), true);
        var message = waiting ? NpcClient.status() : status;
        draw.method_51440(field_22793, class_2561.method_43470(message), left, top + height - 34, width, 0xFFD0D0D0, true);
        super.method_25394(draw, mouseX, mouseY, delta);
    }

    @Override public void method_25419() { field_22787.method_1507(previous); }
    @Override public boolean method_25421() { return false; }
}
