package npc.tools;

import java.util.List;
import static npc.tools.NpcEdits.*;

final class NpcExtras {
    record State(NpcAppearance.Style appearance, NpcDialogueOptions.Settings choices, NpcRoutes.Route route,
                 NpcVisibility.Rule visibility, List<Entry> networks, List<Entry> facts) {}

    record Patch(NpcAppearance.Edit appearance, NpcDialogueOptions.Settings choices, NpcRoutes.Route route,
                 NpcVisibility.Rule visibility) {
        static final Patch EMPTY = new Patch(null, null, null, null);
    }

    static State load(Book book, Target target, Dialogue dialogue) {
        return new State(NpcAppearance.load(book, target), NpcDialogueOptions.load(book, target, dialogue),
                NpcRoutes.load(book, target), NpcVisibility.load(book, target), NpcRoutes.networks(book), NpcVisibility.facts(book));
    }
}
