package dev.vlown.oreui;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Serves the bundled Ore UI page and its settings API on the loopback interface only.
 * Every URL carries a random per-session token, and requests with a foreign Host header are refused.
 */
final class OreUiServer implements AutoCloseable {
	private static final Gson GSON = new Gson();
	private static final Map<String, String> FILES = Map.of(
			"index.html", "text/html; charset=utf-8",
			"app.js", "text/javascript; charset=utf-8",
			"app.css", "text/css; charset=utf-8");

	private final HttpServer server;
	private final String token;
	private volatile boolean closeRequested;
	private volatile boolean meshDirty;

	OreUiServer() throws IOException {
		byte[] bytes = new byte[16];
		new SecureRandom().nextBytes(bytes);
		token = HexFormat.of().formatHex(bytes);
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(Executors.newSingleThreadExecutor(r -> {
			Thread thread = new Thread(r, "vlown-oreui-http");
			thread.setDaemon(true);
			return thread;
		}));
		server.createContext("/" + token + "/", this::handle);
		server.start();
	}

	String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort() + "/" + token + "/index.html";
	}

	boolean closeRequested() {
		return closeRequested;
	}

	/** True once, if a setting that is baked into chunk meshes changed. */
	boolean takeMeshDirty() {
		boolean dirty = meshDirty;
		meshDirty = false;
		return dirty;
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			String host = exchange.getRequestHeaders().getFirst("Host");
			if (host == null || !host.equals("127.0.0.1:" + server.getAddress().getPort())) {
				send(exchange, 403, "text/plain", "forbidden".getBytes(StandardCharsets.UTF_8));
				return;
			}
			String path = exchange.getRequestURI().getPath().substring(token.length() + 2);
			String method = exchange.getRequestMethod();
			boolean sprite = path.matches("sprites/[a-z_]+\\.png");
			if (method.equals("GET") && (sprite || FILES.containsKey(path))) {
				try (InputStream in = OreUiServer.class.getResourceAsStream("/assets/vlown/oreui/" + path)) {
					if (in == null) {
						send(exchange, 404, "text/plain", "missing".getBytes(StandardCharsets.UTF_8));
					} else {
						send(exchange, 200, sprite ? "image/png" : FILES.get(path), in.readAllBytes());
					}
				}
			} else if (method.equals("GET") && path.equals("api/state")) {
				send(exchange, 200, "application/json", GSON.toJson(OreUiSchema.state()).getBytes(StandardCharsets.UTF_8));
			} else if (method.equals("POST") && path.equals("api/set")) {
				set(exchange);
			} else if (method.equals("POST") && path.equals("api/close")) {
				closeRequested = true;
				send(exchange, 204, "text/plain", new byte[0]);
			} else {
				send(exchange, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
			}
		}
	}

	private void set(HttpExchange exchange) throws IOException {
		try {
			JsonObject body = GSON.fromJson(new String(exchange.getRequestBody().readNBytes(4096), StandardCharsets.UTF_8), JsonObject.class);
			String key = body.get("key").getAsString();
			var value = body.get("value").getAsJsonPrimitive();
			int number = value.isBoolean() ? (value.getAsBoolean() ? 1 : 0) : value.getAsInt();
			if (OreUiSchema.apply(key, number)) {
				meshDirty = true;
			}
			send(exchange, 204, "text/plain", new byte[0]);
		} catch (JsonParseException | IllegalArgumentException | IllegalStateException | NullPointerException e) {
			send(exchange, 400, "text/plain", "bad request".getBytes(StandardCharsets.UTF_8));
		}
	}

	private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
		exchange.getResponseHeaders().set("Content-Type", type);
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.sendResponseHeaders(status, status == 204 ? -1 : body.length);
		if (status != 204) {
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
		}
	}

	@Override
	public void close() {
		server.stop(0);
	}
}
