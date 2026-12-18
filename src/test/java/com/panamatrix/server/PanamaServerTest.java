package com.panamatrix.server;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PanamaServerTest {
    private static PanamaServer server;
    private static HttpClient client;
    private static String baseUrl;

    @BeforeAll
    static void startServer() throws IOException {
        server = new PanamaServer(0);
        server.start();
        client = HttpClient.newHttpClient();
        baseUrl = "http://127.0.0.1:" + server.getPort();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void healthEndpointReturnsUp() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/health")).GET().build();
        HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, res.statusCode());
        assertTrue(res.body().contains("\"status\":\"UP\""));
        assertTrue(res.body().contains("\"service\":\"panama-matrix\""));
    }

    @Test
    void priceEndpointCalculatesOptionValues() throws Exception {
        String body = "{\"spot\":100,\"strike\":100,\"yearsToMaturity\":1,\"riskFreeRate\":0.05,\"volatility\":0.2}";
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/price"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, res.statusCode());
        assertTrue(res.body().contains("\"callPrice\":10.4505"));
        assertTrue(res.body().contains("\"putPrice\":5.5735"));
    }

    @Test
    void priceEndpointRejectsInvalidInputs() throws Exception {
        String body = "{\"spot\":-10,\"strike\":100,\"yearsToMaturity\":1,\"riskFreeRate\":0.05,\"volatility\":0.2}";
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/price"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(400, res.statusCode());
        assertTrue(res.body().contains("\"error\""));
    }

    @Test
    void rootServesFrontendHtml() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/")).GET().build();
        HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, res.statusCode());
        assertTrue(res.body().contains("PanamaMatrix"));
        assertTrue(res.body().contains("/api/health"));
    }
}
