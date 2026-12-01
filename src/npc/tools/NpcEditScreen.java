package npc.tools;

import java.util.*;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_4185;
import net.minecraft.class_437;
import net.minecraft.class_638;
import net.minecraft.class_7529;

final class NpcEditScreen extends class_437 {
    private final NpcEdits.Draft draft;
    private final class_638 world;
    private final String[] coordinates;
    private String pose, voice;
    private boolean random;
    private int left, top, width, height;
    private int voiceTop;
    private String status = "";

    NpcEditScreen(NpcEdits.Draft draft, class_638 world) {
        super(class_2561.method_43470("Edit " + draft.target().name()));
        this.draft = draft;
        this.world = world;
        pose = draft.pose();
        random = draft.random();
        voice = String.join("\n", draft.lines());
        var position = draft.position();
        coordinates = position == null ? null : new String[] {
                Double.toString(position.x()), Double.toString(position.y()), Double.toString(position.z())
        };
    }

    @Override protected void method_25426() {
        width = Math.min(428, field_22789 - 16);
        height = Math.min(246, field_22790 - 12);
        left = (field_22789 - width) / 2;
        top = (field_22790 - height) / 2;
        int first = left + 10;
        int buttonWidth = (width - 26) / 2;
        int second = first + buttonWidth + 6;
        voiceTop = top + (coordinates == null ? 76 : 100);
        boolean editable = draft.dialogue() != null;
        button(poseLabel(), first, top + 28, buttonWidth, b -> {
            pose = switch (pose) {
                case "STANDING" -> "SITTING";
                case "SITTING" -> "CROUCHING";
                default -> "STANDING";
            };
            b.method_25355(class_2561.method_43470(poseLabel()));
        });
        if (editable) {
            button(modeLabel(), second, top + 28, buttonWidth, b -> {
                random = !random;
                b.method_25355(class_2561.method_43470(modeLabel()));
            });
        }
        if (coordinates != null) {
            for (int i = 0; i < coordinates.length; i++) {
                int axis = i;
                int x = axisX(i);
                var input = new class_342(field_22793, x + 12, top + 64, axisWidth() - 12, 18,
                        class_2561.method_43470("Spawn " + "XYZ".charAt(i)));
                input.method_1880(32);
                input.method_1852(coordinates[i]);
                input.method_1863(value -> coordinates[axis] = value);
                method_37063(input);
            }
        }
        if (editable) {
            var box = class_7529.method_71507().method_71508(first).method_71512(voiceTop)
                    .method_71509(field_22793, width - 20, Math.max(22, top + height - 60 - voiceTop),
                            class_2561.method_43470("Voice lines"));
            box.method_44402(3612);
            box.method_44400(voice);
            box.method_44401(text -> voice = text);
            method_37063(box);
        }
        button("Stage changes", first, top + height - 30, buttonWidth, b -> save());
        button("Cancel", second, top + height - 30, buttonWidth, b -> method_25419());
    }

    private String poseLabel() {
        return "Pose: " + pose.substring(0,1) + pose.substring(1).toLowerCase(Locale.ROOT);
    }

    private String modeLabel() { return "Voice lines: " + (random ? "Random" : "In order"); }

    private int axisWidth() { return (width - 32) / 3; }
    private int axisX(int index) { return left + 10 + index * (axisWidth() + 6); }

    private void button(String label, int x, int y, int w, class_4185.class_4241 onClick) {
        method_37063(class_4185.method_46430(class_2561.method_43470(label), onClick)
                .method_46434(x, y, w, 20).method_46431());
    }

    private void save() {
        if (field_22787.field_1687 != world) {
            status = "The world changed. Reopen the editor.";
            return;
        }
        var lines = draft.dialogue() == null ? List.<String>of() : voice.strip().lines().toList();
        NpcEdits.Point point;
        try {
            point = coordinates == null ? null : NpcEdits.Point.parse(coordinates[0], coordinates[1], coordinates[2]);
        } catch (IllegalArgumentException e) {
            status = e.getMessage();
            return;
        }
        var newPose = pose;
        boolean newRandom = random;
        status = "Staging changes…";
        NpcClient.runTool(field_22787, "Staging " + draft.target().name(), draft.target().name(),
                book -> book.save(draft, newPose, point, newRandom, lines), result -> {
                    if (field_22787.field_1755 == this) method_25419();
                });
    }

    @Override public void method_25394(class_332 draw, int mouseX, int mouseY, float delta) {
        draw.method_27534(field_22793, class_2561.method_43470("Edit " + draft.target().name()),
                field_22789 / 2, top + 12, 0xFFFFFFFF);
        draw.method_51433(field_22793, coordinates == null ? "Spawn position is set in Typewriter" : "Spawn position",
                left + 10, top + 54, 0xFFFFFFFF, true);
        if (coordinates != null) {
            for (int i = 0; i < coordinates.length; i++) {
                draw.method_51433(field_22793, String.valueOf("XYZ".charAt(i)), axisX(i), top + 69, 0xFFFFFFFF, true);
            }
        }
        String instructions = draft.dialogue() == null ? "Edit this NPC’s dialogue in the Typewriter editor."
                : "Voice lines (one per row)";
        draw.method_51440(field_22793, class_2561.method_43470(instructions), left + 10,
                voiceTop - 12, width - 20, 0xFFFFFFFF, true);
        if (!status.isEmpty()) {
            String message = status.startsWith("Staging") ? NpcClient.status() : status;
            draw.method_51440(field_22793, class_2561.method_43470(message), left + 10,
                    top + height - 54, width - 20, 0xFFFFFFFF, true);
        }
        super.method_25394(draw, mouseX, mouseY, delta);
    }

    @Override public boolean method_25421() { return false; }
}
