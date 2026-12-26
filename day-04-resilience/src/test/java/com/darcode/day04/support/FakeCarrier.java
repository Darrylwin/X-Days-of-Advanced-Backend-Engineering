package com.darcode.day04.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A carrier API whose response time can be changed at any moment. It is used in two ways: embedded
 * in the integration tests, and run on its own by scripts/compare.sh (java FakeCarrier.java 9090).
 * It must be a separate process in the demo: otherwise its threads would be the application's threads.
 * <p>
 * Admin endpoints: PUT /admin/delay?ms=N, GET /admin/stats, POST /admin/reset.
 */
public final class FakeCarrier {

    private final HttpServer server;
    private final AtomicLong delayMillis = new AtomicLong();
    private final AtomicLong calls = new AtomicLong();

    private FakeCarrier(HttpServer server) {
        this.server = server;
    }

    /**
     * Port 0 picks a free port.
     */
    public static FakeCarrier start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        FakeCarrier carrier = new FakeCarrier(server);

        server.createContext("/rates", carrier::handleRates);
        server.createContext("/admin/delay", carrier::handleSetDelay);
        server.createContext("/admin/stats", exchange -> respond(exchange, 200, String.valueOf(carrier.calls())));
        server.createContext("/admin/reset", exchange -> {
            carrier.reset();
            respond(exchange, 200, "ok");
        });

        // Unbounded pool: the carrier itself must never be the bottleneck.
        server.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "fake-carrier");
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
        return carrier;
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public void setDelay(long millis) {
        delayMillis.set(millis);
    }

    /**
     * Number of rate requests received since the last reset, including those the client gave up on.
     */
    public long calls() {
        return calls.get();
    }

    public void reset() {
        calls.set(0);
    }

    private void handleRates(HttpExchange exchange) throws IOException {
        calls.incrementAndGet();
        sleep(delayMillis.get());
        respond(exchange, 200, "1250");
    }

    private void handleSetDelay(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getQuery();
        try {
            if (query == null || !query.startsWith("ms=")) {
                throw new NumberFormatException("missing ms");
            }
            setDelay(Long.parseLong(query.substring(3)));
            respond(exchange, 200, "ok");
        } catch (NumberFormatException e) {
            respond(exchange, 400, "expected ?ms=<milliseconds>");
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 9090;
        FakeCarrier carrier = start(port);
        carrier.setDelay(50);
        System.out.println("Fake carrier listening on " + carrier.baseUrl());
        Thread.currentThread().join();
    }
}