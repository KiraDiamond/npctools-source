package npc.tools;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

public final class NpcCommandTree {
    private static final String ROOT = "npctools";
    private static final String[] SUBCOMMANDS = {"connect", "preview", "stage", "publish", "clear"};

    private NpcCommandTree() {}

    public static <S> void addSuggestions(CommandDispatcher<S> dispatcher) {
        if (dispatcher.getRoot().getChild(ROOT) != null) return;
        var root = LiteralArgumentBuilder.<S>literal(ROOT).executes(ctx -> 1);
        for (String child : SUBCOMMANDS)
            root.then(LiteralArgumentBuilder.<S>literal(child).executes(ctx -> 1));
        dispatcher.register(root);
    }
}
