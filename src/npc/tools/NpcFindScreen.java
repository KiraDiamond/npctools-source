package npc.tools;

import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_4185;
import net.minecraft.class_437;

final class NpcFindScreen extends class_437 {
    private final class_437 previous;
    private String query = "", status = "";
    private int left, top, width;
    private boolean waiting;

    NpcFindScreen(class_437 previous) {
        super(class_2561.method_43470("Find NPC"));
        this.previous = previous;
    }

    @Override protected void method_25426() {
        width = Math.min(300, field_22789 - 24);
        left = (field_22789 - width) / 2;
        top = (field_22790 - 120) / 2;
        var input = new class_342(field_22793, left, top + 30, width, 20,
                class_2561.method_43470("NPC name or instance ID"));
        input.method_1880(100);
        input.method_1852(query);
        input.method_1863(value -> query = value);
        method_37063(input);
        int half = (width - 6) / 2;
        method_37063(class_4185.method_46430(class_2561.method_43470("Open editor"), b -> find())
                .method_46434(left, top + 56, half, 20).method_46431());
        method_37063(class_4185.method_46430(class_2561.method_43470("Back"), b -> method_25419())
                .method_46434(left + half + 6, top + 56, half, 20).method_46431());
    }

    private void find() {
        if (waiting) return;
        var world = field_22787.field_1687;
        if (world == null) return;
        String name = query;
        waiting = true;
        NpcClient.runTool(field_22787, "Finding NPC", "", book -> NpcEdits.Plan.read(book.draft(book.find(name))), draft -> {
            if (field_22787.field_1687 == world && field_22787.field_1755 == this)
                field_22787.method_1507(new NpcEditScreen(draft, world, this));
        }, () -> {
            waiting = false;
            status = NpcClient.status();
        });
    }

    @Override public void method_25394(class_332 draw, int mouseX, int mouseY, float delta) {
        draw.method_51433(field_22793, "NPC name or instance ID", left, top + 15, 0xFFFFFFFF, true);
        draw.method_51440(field_22793, class_2561.method_43470(waiting ? "Finding NPC…" : status),
                left, top + 83, width, 0xFFD0D0D0, true);
        super.method_25394(draw, mouseX, mouseY, delta);
    }

    @Override public void method_25419() { field_22787.method_1507(previous); }
    @Override public boolean method_25421() { return false; }
}
