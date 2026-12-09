package com.healthsync.ai.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Serves the website files (HTML, CSS, JS, images) from the web/ folder. */
public class StaticHandler implements HttpHandler {
    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("html", "text/html; charset=utf-8"),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("js", "application/javascript; charset=utf-8"),
            Map.entry("json", "application/json; charset=utf-8"),
            Map.entry("webmanifest", "application/manifest+json; charset=utf-8"),
            Map.entry("txt", "text/plain; charset=utf-8"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("woff2", "font/woff2"));

    private final Path root;

    public StaticHandler(String webDir) {
        this.root = Path.of(webDir).toAbsolutePath().normalize();
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (path.equals("/")) path = "/index.html";

        Path file = root.resolve(path.substring(1)).normalize();
        boolean head = ex.getRequestMethod().equals("HEAD");
        if (!head && !ex.getRequestMethod().equals("GET")) {
            Http.send(ex, 405, "text/plain", "Method not allowed".getBytes());
            return;
        }
        if (!file.startsWith(root)) {                       // block "../" attacks
            Http.send(ex, 403, "text/plain", "Forbidden".getBytes());
            return;
        }
        if (!Files.isRegularFile(file)) {
            Http.send(ex, 404, "text/plain", "Page not found".getBytes());
            return;
        }
        String name = file.getFileName().toString();
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase();
        var headers = ex.getResponseHeaders();
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Referrer-Policy", "same-origin");
        // Fonts and icons never change, so the browser may keep them. Pages, CSS and JS are re-checked.
        headers.set("Cache-Control", path.startsWith("/assets/") ? "public, max-age=604800" : "no-cache");
        if (ext.equals("html")) headers.set("X-Frame-Options", "DENY");
        String type = TYPES.getOrDefault(ext, "application/octet-stream");
        if (head) {                                          // headers only, no body
            headers.set("Content-Type", type);
            ex.sendResponseHeaders(200, -1);
            ex.close();
            return;
        }
        Http.send(ex, 200, type, Files.readAllBytes(file));
    }
}
