package com.healthsync.ai.server;

import com.healthsync.ai.service.ServiceHub;
import com.healthsync.ai.storage.TextFileStore;
import com.healthsync.ai.web.ApiHandler;
import com.healthsync.ai.web.StaticHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

/** Creates the built-in Java HTTP server and connects the API and static-file handlers. */
public class HealthSyncServer {
    private final HttpServer server;

    public HealthSyncServer(int port, String webDir, String dataDir) throws IOException {
        TextFileStore store = new TextFileStore(dataDir);
        ServiceHub services = new ServiceHub(store);

        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/", new ApiHandler(services));   // JSON endpoints
        server.createContext("/", new StaticHandler(webDir));      // HTML, CSS, JS files
        server.setExecutor(Executors.newFixedThreadPool(8));
    }

    public void start() {
        server.start();
    }

    /** Stops the server (used by tests). */
    public void stop() {
        server.stop(0);
    }
}
