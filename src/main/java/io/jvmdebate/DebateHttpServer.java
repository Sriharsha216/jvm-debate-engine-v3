package io.jvmdebate;

import com.sun.net.httpserver.*;
import com.google.gson.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.*;

public final class DebateHttpServer {

    private static final int PORT = 8080;

    private static final Gson GSON =
        new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .create();

    private static final AtomicBoolean BUSY =
        new AtomicBoolean(false);

    private static void send(
            HttpExchange exchange,
            int status,
            String contentType,
            String body) throws Exception {

        byte[] bytes = body.getBytes(
            StandardCharsets.UTF_8
        );

        exchange.getResponseHeaders().set(
            "Content-Type", contentType + "; charset=UTF-8"
        );

        exchange.getResponseHeaders().set(
            "Cache-Control", "no-store"
        );

        exchange.getResponseHeaders().set(
            "X-Content-Type-Options", "nosniff"
        );

        exchange.sendResponseHeaders(
            status, bytes.length
        );

        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static void json(
            HttpExchange exchange,
            int status,
            Object data) throws Exception {

        send(
            exchange,
            status,
            "application/json",
            GSON.toJson(data)
        );
    }

    private static boolean requireMethod(
            HttpExchange exchange,
            String method) throws Exception {

        if (exchange.getRequestMethod().equals(method)) {
            return true;
        }

        exchange.getResponseHeaders().set(
            "Allow", method
        );

        json(exchange, 405, Map.of(
            "error", "Method not allowed"
        ));

        return false;
    }

    private static void health(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "GET")) return;

        boolean available =
            AIProviderManager.isOllamaAvailable();

        json(exchange, 200, Map.of(
            "server", "ONLINE",
            "ollamaAvailable", available,
            "model", "llama3.2:1b",
            "busy", BUSY.get(),
            "javaVersion",
                System.getProperty("java.version")
        ));
    }

    private static Double finite(double value) {

        return Double.isFinite(value) && value >= 0
            ? value : null;
    }

    private static void metrics(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "GET")) return;

        Map<String, Object> data =
            new LinkedHashMap<>();

        data.put(
            "cpuUsage",
            finite(JVMMonitor.getCpuUsage())
        );

        data.put(
            "heapUsedMB",
            finite(JVMMonitor.getHeapUsedMB())
        );

        data.put(
            "heapUsagePercent",
            finite(JVMMonitor.getHeapUsagePercent())
        );

        data.put(
            "heapMaxMB",
            Runtime.getRuntime().maxMemory()
                / 1048576.0
        );

        data.put("gcEvents", JVMMonitor.getGCCount());
        data.put("gcTimeMs", JVMMonitor.getGCTime());

        data.put(
            "availableProcessors",
            Runtime.getRuntime().availableProcessors()
        );

        data.put("busy", BUSY.get());
        data.put("timestamp", System.currentTimeMillis());

        json(exchange, 200, data);
    }

    private static void debate(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "POST")) return;

        String contentType = exchange.getRequestHeaders()
            .getFirst("Content-Type");

        if (contentType == null ||
                !contentType.toLowerCase(Locale.ROOT)
                    .startsWith("application/json")) {

            json(exchange, 415, Map.of(
                "error", "Expected application/json"
            ));
            return;
        }

        if (!BUSY.compareAndSet(false, true)) {

            json(exchange, 409, Map.of(
                "error", "Another debate is running."
            ));
            return;
        }

        try {

            byte[] bytes = exchange.getRequestBody()
                .readNBytes(32769);

            if (bytes.length > 32768) {

                json(exchange, 413, Map.of(
                    "error", "Request too large."
                ));
                return;
            }

            JsonObject request;

            String question;
            String strategy;

            try {

                request = JsonParser.parseString(
                    new String(
                        bytes, StandardCharsets.UTF_8
                    )
                ).getAsJsonObject();

                question = request.get("question")
                    .getAsString().strip();

                strategy = request.has("strategy")
                    ? request.get("strategy").getAsString()
                    : "adaptive";

            } catch (RuntimeException ex) {

                json(exchange, 400, Map.of(
                    "error", "Invalid request JSON."
                ));
                return;
            }

            if (question.isBlank()
                    || question.length() > 4000
                    || !List.of(
                        "single", "fixed", "adaptive"
                    ).contains(strategy)) {

                json(exchange, 400, Map.of(
                    "error", "Invalid question or strategy."
                ));
                return;
            }

            if (!AIProviderManager.isOllamaAvailable()) {

                json(exchange, 503, Map.of(
                    "error", "Ollama is unavailable."
                ));
                return;
            }

            AdaptiveDebateEngine engine =
                new AdaptiveDebateEngine(
                    AIProviderManager.Mode.LIVE
                );

            var result =
                engine.execute(question, strategy);

            var validation =
                ReferenceFactValidator.validate(
                    question, result.finalAnswer()
                );

            JsonObject response =
                GSON.toJsonTree(result).getAsJsonObject();

            response.add(
                "factualValidation",
                GSON.toJsonTree(validation)
            );

            json(exchange, 200, response);

        } finally {

            BUSY.set(false);
        }
    }

    private static void recording(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "POST")) return;

        if (!BUSY.compareAndSet(false, true)) {
            json(exchange, 409, Map.of(
                "error", "Another execution is running."
            ));
            return;
        }

        try {
            byte[] bytes = exchange.getRequestBody()
                .readNBytes(32769);

            if (bytes.length > 32768) {
                json(exchange, 413, Map.of(
                    "error", "Request too large."
                ));
                return;
            }

            String question;

            try {
                JsonObject request = JsonParser.parseString(
                    new String(bytes, StandardCharsets.UTF_8)
                ).getAsJsonObject();

                question = request.get("question")
                    .getAsString().strip();

            } catch (RuntimeException ex) {
                json(exchange, 400, Map.of(
                    "error", "Invalid request."
                ));
                return;
            }

            if (question.isBlank() || question.length() > 4000) {
                json(exchange, 400, Map.of(
                    "error", "Invalid question."
                ));
                return;
            }

            if (!AIProviderManager.isOllamaAvailable()) {
                json(exchange, 503, Map.of(
                    "error", "Ollama is unavailable."
                ));
                return;
            }

            var result = new JFRMonitor().execute(question);

            json(exchange, 200, result);

        } finally {
            BUSY.set(false);
        }
    }

    private static void downloadRecording(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "GET")) return;

        String prefix = "/api/recordings/";
        String path = exchange.getRequestURI().getPath();

        if (!path.startsWith(prefix)) {
            json(exchange, 404, Map.of("error", "Not found"));
            return;
        }

        String filename = path.substring(prefix.length());

        if (!filename.matches(
                "debate-[0-9a-fA-F-]{36}\\.jfr")) {

            json(exchange, 400, Map.of(
                "error", "Invalid recording filename."
            ));
            return;
        }

        Path directory = Path.of("recordings")
            .toAbsolutePath().normalize();

        Path file = directory.resolve(filename).normalize();

        if (!file.startsWith(directory)
                || !Files.isRegularFile(file)
                || Files.isSymbolicLink(file)) {

            json(exchange, 404, Map.of(
                "error", "Recording not found."
            ));
            return;
        }

        exchange.getResponseHeaders().set(
            "Content-Type", "application/octet-stream"
        );

        exchange.getResponseHeaders().set(
            "Content-Disposition",
            "attachment; filename=\"" + filename + "\""
        );

        exchange.getResponseHeaders().set(
            "Cache-Control", "no-store"
        );

        exchange.sendResponseHeaders(200, Files.size(file));

        try (var output = exchange.getResponseBody()) {
            Files.copy(file, output);
        }
    }

    private static void benchmarks(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "GET")) return;

        Path path = Path.of(
            "quality-benchmark-results.json"
        );

        if (!Files.exists(path)) {

            json(exchange, 404, Map.of(
                "error", "Benchmark results unavailable."
            ));
            return;
        }

        send(
            exchange,
            200,
            "application/json",
            Files.readString(path)
        );
    }


    private static void researchMemory(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "GET")) return;

        var memory =
            new io.jvmdebate.telemetry.MemoryGuardrail();

        json(exchange, 200, memory.sample());
    }

    private static void researchResults(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "GET")) return;

        Path root = Path.of("results");

        List<Object> experiments = new ArrayList<>();

        if (Files.isDirectory(root)) {

            try (var directories = Files.list(root)) {

                for (Path dir : directories.toList()) {

                    if (!Files.isDirectory(dir)
                            || Files.isSymbolicLink(dir)) continue;

                    Path manifest = dir.resolve("manifest.json");
                    Path csv = dir.resolve("ieee-runs.csv");

                    if (!Files.isRegularFile(manifest)
                            || !Files.isRegularFile(csv)
                            || Files.isSymbolicLink(manifest)
                            || Files.isSymbolicLink(csv)) continue;

                    if (Files.size(csv) > 20_000_000) continue;

                    Map<String, Object> item =
                        new LinkedHashMap<>();

                    item.put("id", dir.getFileName().toString());

                    item.put("manifest", JsonParser.parseString(
                        Files.readString(manifest)
                    ));

                    item.put("csv", Files.readString(csv));

                    experiments.add(item);
                }
            }
        }

        json(exchange, 200, experiments);
    }

    private static void researchDebate(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "POST")) return;

        String type = exchange.getRequestHeaders()
            .getFirst("Content-Type");

        if (type == null ||
            !type.toLowerCase(Locale.ROOT)
                .startsWith("application/json")) {

            json(exchange, 415, Map.of(
                "error", "Expected application/json"
            ));
            return;
        }

        if (!BUSY.compareAndSet(false, true)) {

            json(exchange, 409, Map.of(
                "error", "Another execution is running."
            ));
            return;
        }

        try {

            byte[] body = exchange.getRequestBody()
                .readNBytes(32769);

            if (body.length > 32768) {
                json(exchange, 413, Map.of(
                    "error", "Request too large"
                ));
                return;
            }

            String question;

            io.jvmdebate.benchmark.BenchmarkStrategy strategy;

            try {

                var request = JsonParser.parseString(
                    new String(body, StandardCharsets.UTF_8)
                ).getAsJsonObject();

                question = request.get("question")
                    .getAsString().strip();

                strategy =
                    io.jvmdebate.benchmark.BenchmarkStrategy
                        .valueOf(request.get("strategy")
                            .getAsString());

            } catch (RuntimeException ex) {

                json(exchange, 400, Map.of(
                    "error", "Invalid question or strategy"
                ));
                return;
            }

            if (question.isBlank() || question.length() > 4000) {
                json(exchange, 400, Map.of(
                    "error", "Invalid question"
                ));
                return;
            }

            if (!AIProviderManager.isOllamaAvailable()) {
                json(exchange, 503, Map.of(
                    "error", "Ollama unavailable"
                ));
                return;
            }

            var engine =
                new io.jvmdebate.agents.MultiPersonaDebateEngine(
                    strategy
                );

            var result = engine.debate(question, 60000, 42);

            json(exchange, 200, result);

        } finally {
            BUSY.set(false);
        }
    }
    private static void dashboard(HttpExchange exchange)
            throws Exception {

        if (!requireMethod(exchange, "GET")) return;

        if (!exchange.getRequestURI().getPath().equals("/")
                && !exchange.getRequestURI().getPath()
                    .equals("/index.html")) {

            json(exchange, 404, Map.of(
                "error", "Not found"
            ));
            return;
        }

        Path path = Path.of("dashboard/index.html");

        if (!Files.exists(path)) {

            json(exchange, 404, Map.of(
                "error", "Dashboard unavailable."
            ));
            return;
        }

        send(
            exchange,
            200,
            "text/html",
            Files.readString(path)
        );
    }

    @FunctionalInterface
    private interface Handler {
        void handle(HttpExchange exchange)
            throws Exception;
    }

    private static HttpHandler safe(Handler handler) {

        return exchange -> {

            try {

                handler.handle(exchange);

            } catch (Exception ex) {

                System.err.println(ex);

                try {

                    json(exchange, 500, Map.of(
                        "error", "Server execution failed."
                    ));

                } catch (Exception ignored) {}

            } finally {

                exchange.close();
            }
        };
    }

    public static void main(String[] args)
            throws Exception {

        HttpServer server = HttpServer.create(
            new InetSocketAddress("127.0.0.1", PORT),
            0
        );

        server.createContext(
            "/api/health", safe(DebateHttpServer::health)
        );

        server.createContext(
            "/api/metrics", safe(DebateHttpServer::metrics)
        );

        server.createContext(
            "/api/debate", safe(DebateHttpServer::debate)
        );

        server.createContext(
            "/api/benchmarks",
            safe(DebateHttpServer::benchmarks)
        );

        server.createContext(
            "/", safe(DebateHttpServer::dashboard)
        );

        server.createContext(
            "/api/recording",
            safe(DebateHttpServer::recording)
        );

        server.createContext(
            "/api/recordings/",
            safe(DebateHttpServer::downloadRecording)
        );


        server.createContext(
            "/api/research/memory",
            safe(DebateHttpServer::researchMemory)
        );

        server.createContext(
            "/api/research/results",
            safe(DebateHttpServer::researchResults)
        );

        server.createContext(
            "/api/research/debate",
            safe(DebateHttpServer::researchDebate)
        );
        server.setExecutor(
            Executors.newFixedThreadPool(4)
        );

        server.start();

        System.out.println(
            "\n===================================="
        );

        System.out.println("JVM DEBATE ENGINE SERVER");
        System.out.println("STATUS: ONLINE");
        System.out.println("URL: http://127.0.0.1:8080");

        System.out.println(
            "====================================\n"
        );
    }
}


