package com.panamatrix.server;

import com.panamatrix.pricing.BlackScholesPricer;
import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.pricing.OptionPricesAndGreeks;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight embedded HTTP server exposing the PanamaMatrix pricing API,
 * {@code /api/health}, and the static frontend dashboard.
 */
public final class PanamaServer {
    private static final int DEFAULT_PORT = 8080;
    private static final Pattern JSON_NUMBER_FIELD = Pattern.compile(
            "\"([A-Za-z0-9_]+)\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)");

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            ".html", "text/html; charset=utf-8",
            ".css", "text/css; charset=utf-8",
            ".js", "application/javascript; charset=utf-8",
            ".json", "application/json; charset=utf-8",
            ".svg", "image/svg+xml"
    );

    private final HttpServer server;

    public PanamaServer(int port) throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.server.createContext("/api/health", this::handleHealth);
        this.server.createContext("/api/price", this::handlePrice);
        this.server.createContext("/", this::handleStatic);
    }

    public void start() {
        server.start();
    }

    public void stop(int delaySeconds) {
        server.stop(delaySeconds);
    }

    public int getPort() {
        return server.getAddress().getPort();
    }

    public static void main(String[] args) throws IOException {
        int port = resolvePort(args);
        PanamaServer appServer = new PanamaServer(port);
        appServer.start();
        System.out.printf("PanamaMatrix server running at http://localhost:%d%n", appServer.getPort());
        System.out.printf("Health endpoint: http://localhost:%d/api/health%n", appServer.getPort());
    }

    private static int resolvePort(String[] args) {
        if (args != null && args.length > 0) {
            return Integer.parseInt(args[0]);
        }
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            return Integer.parseInt(envPort.trim());
        }
        return DEFAULT_PORT;
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange.getResponseHeaders());
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }

        String payload = String.format(
                Locale.ROOT,
                "{\"status\":\"UP\",\"service\":\"panama-matrix\",\"javaVersion\":\"%s\",\"timestamp\":\"%s\"}",
                escapeJson(System.getProperty("java.version")),
                escapeJson(Instant.now().toString())
        );
        sendJson(exchange, 200, payload);
    }

    private void handlePrice(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange.getResponseHeaders());
        String method = exchange.getRequestMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }

        try {
            Map<String, Double> params;
            if ("POST".equalsIgnoreCase(method)) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                params = parseJsonNumbers(body);
            } else if ("GET".equalsIgnoreCase(method)) {
                params = parseQueryNumbers(exchange.getRequestURI().getRawQuery());
            } else {
                sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
                return;
            }

            OptionInputs inputs = new OptionInputs(
                    requireParam(params, "spot"),
                    requireParam(params, "strike"),
                    requireParam(params, "yearsToMaturity"),
                    requireParam(params, "riskFreeRate"),
                    requireParam(params, "volatility")
            );
            OptionPricesAndGreeks result = BlackScholesPricer.price(inputs);
            sendJson(exchange, 200, toPriceJson(inputs, result));
        } catch (IllegalArgumentException ex) {
            sendJson(exchange, 400, "{\"error\":\"" + escapeJson(ex.getMessage()) + "\"}");
        }
    }

    private void handleStatic(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendText(exchange, 405, "text/plain; charset=utf-8", "Method Not Allowed");
            return;
        }

        String rawPath = exchange.getRequestURI().getPath();
        String relativePath = ("/".equals(rawPath) || rawPath == null || rawPath.isEmpty())
                ? "index.html"
                : rawPath.substring(1);

        if (relativePath.contains("..") || relativePath.contains("\\")) {
            sendText(exchange, 403, "text/plain; charset=utf-8", "Forbidden");
            return;
        }

        byte[] content = loadStaticResource(relativePath);
        if (content == null) {
            sendText(exchange, 404, "text/plain; charset=utf-8", "Not Found");
            return;
        }

        String contentType = resolveContentType(relativePath);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(content);
        }
    }

    private static byte[] loadStaticResource(String relativePath) throws IOException {
        try (InputStream is = PanamaServer.class.getResourceAsStream("/static/" + relativePath)) {
            if (is != null) {
                return is.readAllBytes();
            }
        }
        Path diskPath = Path.of("src", "main", "resources", "static", relativePath).normalize();
        if (Files.isRegularFile(diskPath)) {
            return Files.readAllBytes(diskPath);
        }
        return null;
    }

    private static String resolveContentType(String path) {
        int dot = path.lastIndexOf('.');
        if (dot >= 0) {
            String ext = path.substring(dot).toLowerCase(Locale.ROOT);
            return CONTENT_TYPES.getOrDefault(ext, "application/octet-stream");
        }
        return "application/octet-stream";
    }

    private static Map<String, Double> parseJsonNumbers(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Request body must not be empty");
        }
        Map<String, Double> values = new HashMap<>();
        Matcher matcher = JSON_NUMBER_FIELD.matcher(json);
        while (matcher.find()) {
            values.put(matcher.group(1), Double.parseDouble(matcher.group(2)));
        }
        return values;
    }

    private static Map<String, Double> parseQueryNumbers(String rawQuery) {
        Map<String, Double> values = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return values;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
            String val = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            try {
                values.put(key, Double.parseDouble(val));
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException(key + " must be a valid number");
            }
        }
        return values;
    }

    private static double requireParam(Map<String, Double> params, String name) {
        Double value = params.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Missing required parameter: " + name);
        }
        return value;
    }

    private static String toPriceJson(OptionInputs inputs, OptionPricesAndGreeks r) {
        return String.format(
                Locale.ROOT,
                "{\"inputs\":{\"spot\":%.10g,\"strike\":%.10g,\"yearsToMaturity\":%.10g,\"riskFreeRate\":%.10g,\"volatility\":%.10g},"
                        + "\"result\":{\"callPrice\":%.10f,\"putPrice\":%.10f,\"callDelta\":%.10f,\"putDelta\":%.10f,"
                        + "\"gamma\":%.10f,\"vega\":%.10f,\"callTheta\":%.10f,\"putTheta\":%.10f,\"callRho\":%.10f,\"putRho\":%.10f}}",
                inputs.spot(), inputs.strike(), inputs.yearsToMaturity(), inputs.riskFreeRate(), inputs.volatility(),
                r.callPrice(), r.putPrice(), r.callDelta(), r.putDelta(),
                r.gamma(), r.vega(), r.callTheta(), r.putTheta(), r.callRho(), r.putRho()
        );
    }

    private static void addCorsHeaders(Headers headers) {
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        sendText(exchange, status, "application/json; charset=utf-8", json);
    }

    private static void sendText(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
