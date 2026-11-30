package com.urlcustomdiscs.pack;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Tiny HTTP server built into the plugin: serves the Java resource pack at {@code /URLCustomDiscs.zip}
 * and nothing else. Uses the HTTP server included in Java, no dependency.
 */
public final class PackHttpServer {

    public static final String PATH = "/URLCustomDiscs.zip";

    private final Supplier<Optional<Path>> currentPack;
    private HttpServer server;
    private ExecutorService executor;

    /** {@code currentPack} is read at each request, so a rebuilt pack is served right away. */
    public PackHttpServer(Supplier<Optional<Path>> currentPack) {
        this.currentPack = currentPack;
    }

    public void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            boolean head = "HEAD".equals(method);
            if (!head && !"GET".equals(method)) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            if (!PATH.equals(exchange.getRequestURI().getPath())) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            Optional<Path> pack = currentPack.get().filter(Files::isRegularFile);
            if (pack.isEmpty()) {
                exchange.sendResponseHeaders(503, -1);
                return;
            }
            long size = Files.size(pack.get());
            exchange.getResponseHeaders().set("Content-Type", "application/zip");
            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            if (head) {
                exchange.getResponseHeaders().set("Content-Length", String.valueOf(size));
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            exchange.sendResponseHeaders(200, size);
            try (OutputStream body = exchange.getResponseBody()) {
                Files.copy(pack.get(), body);
            }
        }
    }
}
