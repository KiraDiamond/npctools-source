package npc.tools;

import net.minecraft.*;

public final class NpcTools {
    private static NpcEdits.Target selection;
    private static class_638 selectedWorld;
    private static long lastUse;
    private NpcTools() {}

    static void clearSelection() {
        selection = null;
        selectedWorld = null;
    }

    public static boolean attack(class_310 client) {
        if (client.field_1724 == null || client.field_1687 == null
                || !client.field_1724.method_6047().method_31574(class_1802.field_8184)) return false;
        NpcEdits.Hit hit = npcHit(client);
        if (hit == null) return false;
        clearSelection();
        var world = client.field_1687;
        NpcClient.runTool(client, "Selecting NPC", "", book -> NpcEdits.Plan.read(book.find(hit)), target -> {
            if (client.field_1687 != world) return;
            selection = target;
            selectedWorld = world;
            NpcClient.show(client, "Selected " + target.name() + ". Right-click a block with the carrot on a stick.");
        });
        return true;
    }

    public static boolean use(class_310 client) {
        if (client.field_1724 == null || client.field_1687 == null) return false;
        if (!client.field_1724.method_6047().method_31574(class_1802.field_8184)) return false;
        boolean sneaking = client.field_1724.method_5715();
        NpcEdits.Hit hit = sneaking ? npcHit(client) : null;
        if (hit != null) {
            if (!allowUse()) return true;
            var world = client.field_1687;
            NpcClient.runTool(client, "Opening NPC editor", "", book -> NpcEdits.Plan.read(book.draft(book.find(hit))),
                    draft -> {
                        if (client.field_1687 == world && client.field_1755 == null)
                            client.method_1507(new NpcEditScreen(draft, world));
                    });
            return true;
        }
        if (!(client.field_1765 instanceof class_3965 block) || (!sneaking && selection == null)) return false;
        if (!allowUse()) return true;
        if (!sneaking && (selectedWorld != client.field_1687 || !NpcClient.hasEditor(client))) {
            clearSelection();
            NpcClient.show(client, "Select the NPC again in this world.");
            return true;
        }
        var pos = block.method_17777();
        var shape = client.field_1687.method_8320(pos).method_26218(client.field_1687, pos);
        if (shape.method_1110()) {
            NpcClient.show(client, "Choose a solid surface for the NPC.");
            return true;
        }
        var point = new NpcEdits.Point(pos.method_10263() + 0.5,
                pos.method_10264() + shape.method_1105(class_2350.class_2351.field_11052),
                pos.method_10260() + 0.5);
        if (sneaking) {
            NpcCreateScreen.open(client, null, point);
            return true;
        }
        var npc = selection;
        NpcClient.runTool(client, "Moving " + npc.name(), npc.name(), book -> book.move(npc, point), target -> {
            clearSelection();
        });
        return true;
    }

    private static boolean allowUse() {
        long now = System.nanoTime();
        if (now - lastUse < 400_000_000L) return false;
        lastUse = now;
        return true;
    }

    private static NpcEdits.Hit npcHit(class_310 client) {
        if (!(client.field_1765 instanceof class_3966 hit) || !(hit.method_17782() instanceof class_1657 entity))
            return null;
        var team = entity.method_5781();
        if (team == null || !team.method_1197().startsWith("typewriter-")) return null;
        return new NpcEdits.Hit(client.field_1724.method_5667(), entity.method_5667(),
                client.field_1687.method_27983().method_29177().toString(),
                new NpcEdits.Point(entity.method_23317(), entity.method_23318(), entity.method_23321()));
    }
}
