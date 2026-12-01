package npc.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_408;
import net.minecraft.class_410;
import net.minecraft.class_437;
import net.minecraft.class_634;

public final class NpcClient {
    private static final System.Logger LOG = System.getLogger("NPC Tools");
    private static class_634 server;
    private static TypewriterLink.Address editor;
    private static NpcPlan preview;
    private static PublishBatch pending;
    private static boolean busy;
    private static String status = "Copy an authorized Typewriter link, then select Use copied editor link.";

    private record PublishBatch(Map<String, JsonObject> expected) {}
    private NpcClient() {}

    static String status() { return status; }

    public static boolean handle(String input) {
        String command = input.strip();
        if (!command.equals("/npctools") && !command.startsWith("/npctools ")) return false;
        var client = class_310.method_1551();
        var connection = session(client);
        if (busy) {
            show(client, "A Typewriter request is already running.");
            return true;
        }
        try {
            switch (command) {
                case "/npctools connect" -> {
                    if (connection == null) throw new IllegalArgumentException("Join the Minecraft server first.");
                    connect(client, connection, TypewriterLink.Address.from(client.field_1774.method_1460()));
                }
                case "/npctools preview" -> {
                    preview = null;
                    preview = NpcPlan.parse(client.field_1774.method_1460());
                    show(client, preview.name() + " [" + preview.id() + "] at " + preview.x() + " " + preview.y()
                            + " " + preview.z() + " in " + preview.world() + ". Pose " + preview.pose()
                            + ", look " + preview.look() + ", " + preview.lines().size() + " " + preview.dialogue()
                            + " line(s)" + (preview.disc().isEmpty() ? "." : ", disc " + preview.disc() + " once per player.")
                            + " Use /npctools stage when ready.");
                }
                case "/npctools stage" -> {
                    if (preview == null) throw new IllegalArgumentException("Use /npctools preview first.");
                    stage(client, editor, preview, ignored -> {});
                }
                case "/npctools publish" -> publish(client, editor, null);
                case "/npctools clear" -> {
                    editor = null;
                    preview = null;
                    pending = null;
                    NpcTools.clearSelection();
                    show(client, "Cleared the editor link and local preview.");
                }
                default -> show(client, "Commands: /npctools connect, /npctools preview, /npctools stage, /npctools publish, /npctools clear.");
            }
        } catch (IllegalArgumentException e) {
            show(client, e.getMessage());
        }
        return true;
    }

    private static class_634 session(class_310 client) {
        var connection = client.method_1562();
        if (connection != server) {
            server = connection;
            editor = null;
            preview = null;
            pending = null;
            NpcTools.clearSelection();
        }
        return connection;
    }

    static boolean hasEditor(class_310 client) {
        return session(client) != null && editor != null;
    }

    @FunctionalInterface
    interface ToolEdit<T> { NpcEdits.Plan<T> prepare(NpcEdits.Book book) throws Exception; }

    static <T> void runTool(class_310 client, String action, String name,
                            ToolEdit<T> prepare, Consumer<T> done) {
        runTool(client, action, name, prepare, done, () -> {});
    }

    static <T> void runTool(class_310 client, String action, String name,
                            ToolEdit<T> prepare, Consumer<T> done, Runnable finished) {
        class_634 connection = session(client);
        TypewriterLink.Address target = editor;
        if (connection == null || target == null) {
            show(client, "Connect to Typewriter with F8 first.");
            finished.run();
            return;
        }
        if (busy) {
            show(client, "A Typewriter request is already running.");
            finished.run();
            return;
        }
        busy = true;
        PublishBatch prior = pending;
        show(client, action + "…");
        CompletableFuture.runAsync(() -> {
            NpcEdits.Plan<T> plan = null;
            PublishBatch result = prior;
            String statusMessage = null;
            boolean success = false;
            boolean writing = false;
            try (var link = TypewriterLink.open(target)) {
                var pages = link.pages();
                boolean owned = TypewriterPublisher.owned(link.stagingState(), clean(pages), prior == null ? null : prior.expected());
                plan = prepare.prepare(new NpcEdits.Book(pages));
                if (!plan.changes().isEmpty() || !plan.pages().isEmpty()) {
                    if (plan.changes().stream().anyMatch(c -> c.create() && NpcEdits.text(c.entry(), "type").equals(NpcRoutes.NETWORK)))
                        link.requireRoadNetwork();
                    writing = true;
                    for (var page : plan.pages()) {
                        checkConnection(client, connection);
                        link.create(page);
                        pages.put(page.get("id").getAsString(), page.deepCopy());
                    }
                    for (var change : plan.changes()) {
                        checkConnection(client, connection);
                        link.apply(change);
                        JsonArray entries = pages.get(change.page()).getAsJsonArray("entries");
                        if (!change.create()) entries.asList().removeIf(e ->
                                e.getAsJsonObject().get("id").equals(change.entry().get("id")));
                        entries.add(change.entry());
                    }
                    var expected = clean(pages);
                    boolean verified = expected.equals(clean(link.pages()));
                    result = owned && verified ? new PublishBatch(expected) : null;
                    statusMessage = "Staged " + name + ". Use /npctools publish when ready."
                            + (result == null ? " You’ll be asked to confirm the combined changes." : "");
                } else if (!name.isEmpty()) {
                    statusMessage = name + " already has those settings.";
                }
                success = true;
            } catch (IllegalArgumentException | ImportConflict e) {
                statusMessage = e.getMessage();
            } catch (Exception e) {
                statusMessage = action + " failed. " + TypewriterLink.explain(e);
                if (writing) statusMessage += " Check Typewriter for partially staged edits.";
                LOG.log(System.Logger.Level.WARNING, statusMessage);
            }
            if (!success && writing) result = null;
            var finalResult = result;
            var finalPlan = plan;
            var finalMessage = statusMessage;
            var completed = success;
            client.execute(() -> {
                busy = false;
                if (connection != client.method_1562()) return;
                pending = finalResult;
                if (finalMessage != null) show(client, finalMessage);
                if (completed) done.accept(finalPlan.result());
                finished.run();
            });
        });
    }

    static void openRouteEditor(class_310 client, class_437 screen, NpcRoutes.Content content, Consumer<String> finished) {
        var connection = session(client);
        var target = editor;
        if (connection == null || target == null || busy) {
            String message = busy ? "A Typewriter request is already running." : "Connect to Typewriter with F8 first.";
            show(client, message);
            finished.accept(message);
            return;
        }
        busy = true;
        show(client, "Opening Typewriter’s route editor…");
        CompletableFuture.runAsync(() -> {
            boolean success = false;
            String status;
            try (var link = TypewriterLink.open(target)) {
                checkConnection(client, connection);
                link.openRouteEditor(content);
                success = true;
                status = content.nodes() ? "Click the route markers in patrol order. Sneak twice to exit, then publish."
                        : "Use Typewriter’s hotbar to mark roads and exclusions. Recalculate and save before exiting.";
            } catch (Exception e) {
                status = "Could not open the route editor. Publish the route setup first. " + TypewriterLink.explain(e);
            }
            var message = status;
            var opened = success;
            client.execute(() -> {
                busy = false;
                if (client.method_1562() != connection) return;
                if (opened && client.field_1755 == screen) client.method_1507(null);
                show(client, message);
                finished.accept(message);
            });
        });
    }

    private static void connect(class_310 client, class_634 connection, TypewriterLink.Address target) {
        editor = null;
        pending = null;
        NpcTools.clearSelection();
        busy = true;
        show(client, "Checking Typewriter at " + target.endpoint() + "…");
        CompletableFuture.runAsync(() -> {
            String failure = null;
            try (var link = TypewriterLink.open(target)) {
                link.pages();
            } catch (Exception e) {
                failure = "Typewriter connection to " + target.endpoint() + " failed. " + TypewriterLink.explain(e);
                LOG.log(System.Logger.Level.WARNING, failure);
            }
            var result = failure;
            client.execute(() -> {
                busy = false;
                if (connection != client.method_1562()) return;
                if (result == null) {
                    editor = target;
                    show(client, "Typewriter link verified at " + target.endpoint() + ". Copy your JSON and use /npctools preview.");
                } else show(client, result);
            });
        });
    }

    static void stageNewNpc(class_310 client, NpcPlan plan, Consumer<Boolean> finished) {
        session(client);
        stage(client, editor, plan, finished);
    }

    private static void stage(class_310 client, TypewriterLink.Address target, NpcPlan plan, Consumer<Boolean> finished) {
        var connection = client.method_1562();
        if (connection == null || target == null)
            throw new IllegalArgumentException("Copy the /tw connect link and use /npctools connect while on your server.");
        if (busy) throw new IllegalArgumentException("A Typewriter request is already running.");
        busy = true;
        var prior = pending;
        show(client, "Staging " + plan.name() + " in Typewriter…");
        CompletableFuture.runAsync(() -> {
            PublishBatch result = prior;
            String message;
            String phase = "Skin lookup";
            boolean success = false;
            try {
                var pages = plan.pages(TypewriterLink.fetchSkin(plan.skin()));
                phase = "Editor connection";
                try (var link = TypewriterLink.open(target)) {
                    phase = "Reading Typewriter pages";
                    var current = link.pages();
                    boolean readyToPublish = TypewriterPublisher.owned(link.stagingState(), clean(current),
                            prior == null ? null : prior.expected());
                    var fresh = new ArrayList<JsonObject>();
                    for (JsonObject page : pages) {
                        String id = page.get("id").getAsString();
                        var existing = current.get(id);
                        if (existing != null) {
                            if (!sameImport(existing, page))
                                throw new ImportConflict("This NPC ID already exists with different data. Use a new ID or edit the existing NPC.");
                        } else {
                            String pageName = page.get("name").getAsString();
                            if (current.values().stream().anyMatch(p -> p.get("name").getAsString().equalsIgnoreCase(pageName)))
                                throw new ImportConflict("A Typewriter page already uses this name. Choose a different NPC ID.");
                            fresh.add(page);
                        }
                    }
                    for (var page : fresh) {
                        checkConnection(client, connection);
                        phase = "Staging " + page.get("type").getAsString();
                        link.create(page);
                        current.put(page.get("id").getAsString(), page);
                    }
                    if (fresh.isEmpty()) {
                        message = "This NPC already exists with matching pages.";
                    } else {
                        var expected = clean(current);
                        result = readyToPublish && expected.equals(clean(link.pages())) ? new PublishBatch(expected) : null;
                        message = "Staged " + plan.name() + ". Use /npctools publish when ready."
                                + (result == null ? " You’ll be asked to confirm the combined changes." : "");
                    }
                }
                success = true;
            } catch (ImportConflict e) {
                message = e.getMessage();
            } catch (Exception e) {
                message = phase + " failed. " + TypewriterLink.explain(e);
                if (phase.startsWith("Staging")) message += " Use /npctools publish to check the current staged state.";
                LOG.log(System.Logger.Level.WARNING, message);
            }
            var finalResult = result;
            var finalMessage = message;
            var completed = success;
            client.execute(() -> {
                busy = false;
                if (connection != client.method_1562()) {
                    editor = null;
                    preview = null;
                    pending = null;
                    finished.accept(false);
                    return;
                }
                pending = finalResult;
                show(client, finalMessage);
                finished.accept(completed);
            });
        });
    }

    private static void publish(class_310 client, TypewriterLink.Address target, Map<String, JsonObject> approved) {
        var connection = session(client);
        if (connection == null || target == null || target != editor)
            throw new IllegalArgumentException("Connect to Typewriter with F8 first.");
        if (busy) {
            show(client, "A Typewriter request is already running.");
            return;
        }
        busy = true;
        PublishBatch prior = pending;
        class_437 parent = client.field_1755 instanceof class_408 ? null : client.field_1755;
        show(client, "Checking staged Typewriter changes…");
        CompletableFuture.runAsync(() -> {
            Map<String, JsonObject> needsApproval = null;
            String message = null;
            boolean complete = false;
            try (var link = TypewriterLink.open(target)) {
                var current = clean(link.pages());
                String state = link.stagingState();
                if ("published".equals(state)) {
                    complete = true;
                    message = "Typewriter is already in production. There are no staged changes.";
                } else if ("publishing".equals(state)) {
                    message = "Typewriter is publishing. Run /npctools publish again to check its status.";
                } else if (!"staging".equals(state)) {
                    message = "Typewriter didn’t report its staging state. Reconnect before publishing.";
                } else if (TypewriterPublisher.approvalRequired(current, prior == null ? null : prior.expected(), approved)) {
                    needsApproval = current;
                } else {
                    checkConnection(client, connection);
                    client.execute(() -> show(client, "Publishing Typewriter changes…"));
                    TypewriterPublisher.publish(link, target, current);
                    complete = true;
                    message = "Typewriter changes are live.";
                }
            } catch (IllegalArgumentException | ImportConflict e) {
                message = e.getMessage();
            } catch (Exception e) {
                message = "Publishing could not be confirmed. " + TypewriterLink.explain(e);
                LOG.log(System.Logger.Level.WARNING, message);
            }
            var review = needsApproval;
            var finalMessage = message;
            var published = complete;
            client.execute(() -> {
                busy = false;
                if (connection != client.method_1562() || target != editor) return;
                if (published) pending = null;
                if (finalMessage != null) show(client, finalMessage);
                if (review == null) return;
                if (client.field_1755 != null && client.field_1755 != parent) {
                    show(client, "Run /npctools publish again when you’re ready to review all staged changes.");
                    return;
                }
                client.method_1507(new class_410(confirmed -> {
                    client.method_1507(parent);
                    if (!confirmed) {
                        show(client, "Publish cancelled. Changes are still staged.");
                        return;
                    }
                    if (connection != client.method_1562() || target != editor) {
                        show(client, "The server connection changed. Reconnect to Typewriter first.");
                        return;
                    }
                    publish(client, target, review);
                }, class_2561.method_43470("Publish all staged changes?"),
                        class_2561.method_43470("Typewriter will make all staged edits live, including changes made outside NPC Tools."),
                        class_2561.method_43470("Publish all"), class_2561.method_43470("Cancel")));
            });
        });
    }

    private static void checkConnection(class_310 client, class_634 connection) throws ImportConflict {
        if (connection != client.method_1562()) throw new ImportConflict("Minecraft server changed. Import stopped.");
    }

    private static Map<String, JsonObject> clean(Map<String, JsonObject> pages) {
        return TypewriterPublisher.snapshot(pages);
    }

    private static JsonObject withoutVersion(JsonObject page) {
        var copy = page.deepCopy();
        copy.remove("version");
        return copy;
    }

    private static boolean sameImport(JsonObject existing, JsonObject generated) {
        var comparable = withoutVersion(existing);
        if (comparable.has("chapter") && "npc_ai".equals(comparable.get("chapter").getAsString()))
            comparable.addProperty("chapter", "npc_tools");
        return comparable.equals(withoutVersion(generated));
    }

    static void show(class_310 client, String text) {
        status = text;
        client.field_1705.method_1743().method_1812(class_2561.method_43470("[NPC Tools] " + text));
    }

    private static final class ImportConflict extends Exception {
        ImportConflict(String message) { super(message); }
    }
}
