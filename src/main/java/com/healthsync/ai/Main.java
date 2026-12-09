package com.healthsync.ai;

import com.healthsync.ai.server.HealthSyncServer;

/** Entry point: starts the HealthSync AI web server. */
public class Main {
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0])
                : Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        String dataDir = System.getenv().getOrDefault("DATA_DIR", "data");
        new HealthSyncServer(port, "web", dataDir).start();
        System.out.println("HealthSync AI is running on port " + port);
    }
}
