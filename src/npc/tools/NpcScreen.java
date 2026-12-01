package npc.tools;

import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_4185;
import net.minecraft.class_437;

public final class NpcScreen extends class_437 {
    private int left, top, panelWidth;

    public NpcScreen() {
        super(class_2561.method_43470("NPC Tools"));
    }

    @Override protected void method_25426() {
        panelWidth = Math.min(field_22789 - 20, 336);
        left = (field_22789 - panelWidth) / 2;
        top = Math.max(8, (field_22790 - 198) / 2);
        int buttonWidth = (panelWidth - 32) / 2;
        int first = left + 12;
        int second = first + buttonWidth + 8;
        var tab = method_37063(class_4185.method_46430(class_2561.method_43470("Tools"), b -> {})
                .method_46434(first, top + 28, buttonWidth, 20).method_46431());
        tab.field_22763 = false;
        method_37063(class_4185.method_46430(class_2561.method_43470("New NPC"), b -> NpcCreateScreen.open(field_22787, this, null))
                .method_46434(second, top + 28, buttonWidth, 20).method_46431());
        button("Use copied editor link", "connect", first, top + 53, buttonWidth);
        button("Preview copied JSON", "preview", second, top + 53, buttonWidth);
        button("Stage copied JSON", "stage", first, top + 78, buttonWidth);
        button("Publish changes", "publish", second, top + 78, buttonWidth);
        method_37063(class_4185.method_46430(class_2561.method_43470("Find NPC"), b ->
                field_22787.method_1507(new NpcFindScreen(this)))
                .method_46434(first, top + 133, panelWidth - 24, 20).method_46431());
        button("Clear link and preview", "clear", first, top + 164, buttonWidth);
        method_37063(class_4185.method_46430(class_2561.method_43470("Close"), b -> method_25419())
                .method_46434(second, top + 164, buttonWidth, 20).method_46431());
    }

    private void button(String label, String command, int x, int y, int width) {
        method_37063(class_4185.method_46430(class_2561.method_43470(label),
                button -> NpcClient.handle("/npctools " + command))
                .method_46434(x, y, width, 20).method_46431());
    }

    @Override public void method_25394(class_332 draw, int mouseX, int mouseY, float delta) {
        draw.method_27534(field_22793, class_2561.method_43470("NPC Tools"),
                field_22789 / 2, top + 12, 0xFFFFFFFF);
        draw.method_51440(field_22793, class_2561.method_43470(NpcClient.status()), left + 12,
                top + 104, panelWidth - 24, 0xFFFFFFFF, true);
        super.method_25394(draw, mouseX, mouseY, delta);
    }

    @Override public boolean method_25421() { return false; }
}
