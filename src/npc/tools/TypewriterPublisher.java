package npc.tools;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.TimeUnit;

final class TypewriterPublisher {
    private TypewriterPublisher() {}

    static Map<String, JsonObject> snapshot(Map<String, JsonObject> pages) {
        var result = new HashMap<String, JsonObject>();
        pages.forEach((id, page) -> {
            var copy = page.deepCopy();
            copy.remove("version");
            result.put(id, copy);
        });
        return Map.copyOf(result);
    }

    static boolean owned(String state, Map<String, JsonObject> current, Map<String, JsonObject> pending) {
        return "published".equals(state) || (pending != null && current.equals(pending));
    }

    static boolean approvalRequired(Map<String, JsonObject> current, Map<String, JsonObject> pending,
                                    Map<String, JsonObject> approved) {
        if (approved != null) {
            if (!current.equals(approved))
                throw new IllegalArgumentException("Staged edits changed after confirmation. Run /npctools publish to review again.");
            return false;
        }
        return !current.equals(pending);
    }

    static void publish(TypewriterLink link, TypewriterLink.Address address,
                        Map<String, JsonObject> expected) throws Exception {
        Exception requestError = null;
        try {
            if (link.requestPublish()) return;
        } catch (Exception e) {
            requestError = e;
        }

        // Typewriter can acknowledge before the reload completes, or close the socket during the reload.
        // Verify the saved pages through a fresh connection without sending another publish.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        boolean sawStaging = false;
        do {
            Thread.sleep(900);
            try (var check = TypewriterLink.open(address)) {
                var actual = snapshot(check.pages());
                if ("published".equals(check.stagingState())) {
                    if (expected.equals(actual)) return;
                    throw new IllegalArgumentException("Typewriter reports production, but the pages changed during publishing. Review before retrying.");
                }
                if ("staging".equals(check.stagingState())) sawStaging = true;
            } catch (IllegalArgumentException e) {
                throw e;
            } catch (Exception ignored) {}
        } while (System.nanoTime() < deadline);
        if (sawStaging)
            throw new TypewriterLink.EditorFailure("Typewriter still has staged edits. Run /npctools publish to check them again.");
        if (requestError != null) throw requestError;
        throw new TypewriterLink.EditorFailure("Typewriter received the publish request, but its production state could not be verified.");
    }
}
