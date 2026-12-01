package npc.tools;

import com.google.gson.*;
import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.SSLException;

final class TypewriterLink implements WebSocket.Listener, AutoCloseable {
    private static final int DEFAULT_SOCKET_PORT = 9092;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private final CompletableFuture<Void> ready = new CompletableFuture<>();
    private final Map<Integer, CompletableFuture<JsonElement>> acknowledgements = new ConcurrentHashMap<>();
    private final StringBuilder fragments = new StringBuilder();
    private volatile String stage = "";
    private WebSocket socket;
    private int sequence;

    record Address(URI socketUri, String origin) {
        static Address from(String clipboard) {
            try {
                URI address = URI.create(clipboard.strip());
                if (!Set.of("http","https").contains(address.getScheme()) || address.getHost() == null
                        || address.getUserInfo() != null || address.getRawFragment() == null
                        || !address.getRawFragment().startsWith("/connect?")) throw new IllegalArgumentException();
                var params = new HashMap<String,String>();
                for (String part : address.getRawFragment().substring(9).split("&")) {
                    int i = part.indexOf('=');
                    if (i > 0) params.put(part.substring(0,i), URLDecoder.decode(part.substring(i+1), StandardCharsets.UTF_8));
                }
                String host = params.get("host");
                String token = params.get("token");
                if (host == null || !host.matches("[a-zA-Z0-9.-]{1,253}") || token == null
                        || !UUID.fromString(token).toString().equalsIgnoreCase(token)) throw new IllegalArgumentException();
                boolean secure = "true".equals(params.get("secure")) || "https".equals(address.getScheme());
                int port = params.containsKey("port") ? Integer.parseInt(params.get("port")) : DEFAULT_SOCKET_PORT;
                if (port < 1 || port > 65535) throw new IllegalArgumentException();
                int originPort = address.getPort();
                String origin = address.getScheme() + "://" + address.getHost()
                        + (originPort < 0 ? "" : ":" + originPort);
                return new Address(URI.create((secure ? "wss://" : "ws://") + host + ":" + port
                        + "/socket.io/?EIO=4&transport=websocket&token=" + token), origin);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Copy your private /tw connect link, then run /npctools connect.");
            }
        }
        String endpoint() { return socketUri.getHost() + ":" + socketUri.getPort(); }
        @Override public String toString() { return "Typewriter editor connection"; }
    }

    static TypewriterLink open(Address address) throws Exception {
        var client = new TypewriterLink();
        try {
            client.socket = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8))
                    .header("Origin", address.origin())
                    .buildAsync(address.socketUri(), client).get(10, TimeUnit.SECONDS);
            client.ready.get(8, TimeUnit.SECONDS);
            return client;
        } catch (Exception e) {
            client.close();
            throw e;
        }
    }

    @Override public void onOpen(WebSocket ws) { ws.request(1); }

    @Override public CompletionStage<?> onText(WebSocket ws, CharSequence text, boolean last) {
        try {
            if (text.length() + fragments.length() > 16_777_216) {
                throw new IllegalStateException("Typewriter packet too large");
            }
            fragments.append(text);
            if (last) {
                String packet = fragments.toString();
                fragments.setLength(0);
                handle(ws, packet);
            }
        } catch (RuntimeException e) {
            fail(e);
            ws.abort();
        } finally {
            ws.request(1);
        }
        return null;
    }

    private void handle(WebSocket ws, String packet) {
        if (packet.startsWith("0")) {
            ws.sendText("40", true);
        } else if (packet.startsWith("2")) {
            ws.sendText("3" + packet.substring(1), true);
        } else if (packet.startsWith("40")) {
            ready.complete(null);
        } else if (packet.startsWith("44")) {
            fail(new EditorFailure("Typewriter rejected the editor session. Copy a fresh link while the linked account is online."));
        } else if (packet.startsWith("43")) {
            int start = packet.indexOf('[', 2);
            if (start < 3) return;
            int id = Integer.parseInt(packet.substring(2, start));
            var future = acknowledgements.get(id);
            if (future == null || future.isDone()) return;
            var envelope = JsonParser.parseString(packet.substring(start)).getAsJsonArray();
            if (envelope.isEmpty()) {
                future.complete(JsonNull.INSTANCE);
                return;
            }
            var value = envelope.get(0);
            try {
                future.complete(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                        ? JsonParser.parseString(value.getAsString()) : value);
            } catch (JsonParseException e) {
                future.completeExceptionally(new EditorFailure("Typewriter returned an unexpected acknowledgement."));
            }
        } else if (packet.startsWith("42[\"stagingState\",")) {
            var args = JsonParser.parseString(packet.substring(2)).getAsJsonArray();
            if (args.size() > 1) stage = args.get(1).getAsString();
        }
    }

    @Override public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
        fail(new EditorFailure("Typewriter closed the editor connection."));
        return null;
    }

    @Override public void onError(WebSocket ws, Throwable error) { fail(error); }

    private void fail(Throwable error) {
        ready.completeExceptionally(error);
        acknowledgements.values().forEach(future -> future.completeExceptionally(error));
    }

    JsonElement request(String event, String payload) throws Exception {
        int id = ++sequence;
        var reply = new CompletableFuture<JsonElement>();
        acknowledgements.put(id, reply);
        try {
            socket.sendText("42" + id + NpcPlan.arr(event, payload), true).get(8, TimeUnit.SECONDS);
            return reply.get(event.equals("publish") ? 35 : 14, TimeUnit.SECONDS);
        } finally {
            acknowledgements.remove(id);
        }
    }

    Map<String, JsonObject> pages() throws Exception {
        var map = new LinkedHashMap<String, JsonObject>();
        var result = request("fetch", "pages");
        if (!result.isJsonArray()) throw new EditorFailure("Typewriter did not return a page list.");
        for (var page : result.getAsJsonArray()) {
            JsonObject data = page.getAsJsonObject();
            map.put(data.get("id").getAsString(), data);
        }
        return map;
    }

    String stagingState() { return stage; }

    void create(JsonObject page) throws Exception { requireSuccess(request("createPage", page.toString())); }
    void requireRoadNetwork() throws Exception {
        var catalog = request("fetch", "extensions");
        if (catalog.isJsonArray()) {
            for (var extension : catalog.getAsJsonArray()) {
                if (!extension.isJsonObject()) continue;
                for (var entry : NpcEdits.elements(extension.getAsJsonObject(), "entries")) {
                    if (entry.isJsonObject() && NpcEdits.text(entry.getAsJsonObject(), "id").equals(NpcRoutes.NETWORK)) return;
                }
            }
        }
        throw new IllegalArgumentException("Install Typewriter's Road Network extension on the server to use movement.");
    }

    void openRouteEditor(NpcRoutes.Content content) throws Exception {
        var entry = content.entry();
        String mode = content.nodes() ? "com.typewritermc.roadnetwork.SelectRoadNodeCollectionContentMode"
                : "com.typewritermc.roadnetwork.content.RoadNetworkContentMode";
        requireSuccess(request("contentModeRequest", NpcPlan.obj("contentMode", mode, "data", NpcPlan.obj(
                "pageId", entry.page(), "entryId", entry.id(), "fieldPath", content.nodes() ? "nodes" : "artifactId")).toString()));
    }

    void apply(NpcEdits.Change change) throws Exception {
        String event = change.create() ? "createEntry" : "updateCompleteEntry";
        requireSuccess(request(event, NpcPlan.obj("pageId", change.page(), "entry", change.entry()).toString()));
    }
    boolean requestPublish() throws Exception {
        var reply = request("publish", "");
        if (reply.isJsonNull()) return false;
        requireSuccess(reply);
        return true;
    }

    private static void requireSuccess(JsonElement reply) throws EditorFailure {
        if (reply.isJsonNull()) throw new EditorFailure("Typewriter returned an empty acknowledgement.");
        if (!reply.getAsJsonObject().get("success").getAsBoolean())
            throw new EditorFailure("Typewriter rejected the edit. Check the server's Typewriter log.");
    }

    @Override public void close() {
        if (socket != null) socket.abort();
    }

    static JsonObject fetchSkin(String username) throws Exception {
        if (username.isEmpty()) return NpcPlan.obj("texture", "", "signature", "");
        var account = getJson("https://api.mojang.com/users/profiles/minecraft/" + username);
        String id = account.get("id").getAsString();
        if (!id.matches("[0-9a-f]{32}")) throw new EditorFailure("Mojang returned an invalid Minecraft profile.");
        var profile = getJson("https://sessionserver.mojang.com/session/minecraft/profile/" + id + "?unsigned=false");
        for (var item : profile.getAsJsonArray("properties")) {
            var property = item.getAsJsonObject();
            if (!"textures".equals(property.get("name").getAsString())) continue;
            String texture = property.get("value").getAsString(), sig = property.get("signature").getAsString();
            if (texture.length() > 8192 || sig.length() > 8192 || texture.isBlank() || sig.isBlank()) break;
            return NpcPlan.obj("texture", texture, "signature", sig);
        }
        throw new EditorFailure("Mojang returned no signed skin.");
    }

    private static JsonObject getJson(String url) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8)).GET().build();
        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200)
            throw new EditorFailure("Mojang returned HTTP " + response.statusCode() + ". Check the skin username.");
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    static String explain(Throwable e) {
        boolean ioFailure = false;
        Throwable root = e;
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            root = cause;
            if (cause instanceof EditorFailure problem) return problem.getMessage();
            if (cause instanceof WebSocketHandshakeException problem) {
                int code = problem.getResponse().statusCode();
                if (code == 401 || code == 403)
                    return "Editor authorization was refused (HTTP " + code + "). Copy a fresh Typewriter link.";
                return "The editor WebSocket upgrade was refused (HTTP " + code + "). Check the editor host and port.";
            }
            if (cause instanceof SSLException) return "The endpoint's TLS certificate or secure-port setting could not be verified.";
            if (cause instanceof UnknownHostException) return "The endpoint hostname could not be resolved.";
            if (cause instanceof ConnectException) return "The endpoint refused the connection. Check that its port is open and running.";
            if (cause instanceof HttpTimeoutException || cause instanceof TimeoutException)
                return "The endpoint did not respond before the timeout.";
            if (cause instanceof SocketException || cause instanceof EOFException)
                return "The endpoint closed the network connection.";
            if (cause instanceof IOException) ioFailure = true;
        }
        if (ioFailure) return "The endpoint could not be reached.";
        return "Unexpected " + root.getClass().getSimpleName() + ".";
    }

    static final class EditorFailure extends IOException {
        EditorFailure(String message) { super(message); }
    }
}
