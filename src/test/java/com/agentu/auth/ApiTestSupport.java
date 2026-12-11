package com.agentu.auth;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.agentu.AgentUApplication;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Starts one real HTTP server for the auth tests and provides a small JSON client.
 *
 * <p>Tests use random email addresses instead of deleting database rows, so they stay independent
 * and can run in any order.</p>
 */
abstract class ApiTestSupport {

    static final String MOCK_PREFIX = "mock-google:";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    protected static ConfigurableApplicationContext context;
    protected static ApiClient api;

    @BeforeAll
    static void startBackend() {
        String database = "jdbc:h2:mem:auth-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE";
        context = new SpringApplicationBuilder(AgentUApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=" + database,
                "--spring.jpa.hibernate.ddl-auto=create-drop");

        int port = ((WebServerApplicationContext) context).getWebServer().getPort();
        api = new ApiClient("http://localhost:" + port);
    }

    @AfterAll
    static void stopBackend() {
        if (context != null) {
            context.close();
        }
    }

    protected static String uniqueEmail() {
        return "zain." + UUID.randomUUID() + "@example.test";
    }

    protected static String signInBody(String email) {
        return "{\"serverAuthCode\":\"" + MOCK_PREFIX + email + "\"}";
    }

    protected static ApiClient.Reply signIn(String email) {
        return api.post("/api/auth/google", signInBody(email), null);
    }

    protected static String tokenFor(String email) {
        return signIn(email).text("$.accessToken");
    }

    /** Minimal HTTP client with JSON helpers. */
    static final class ApiClient {

        private final String baseUrl;

        ApiClient(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        Reply get(String path, String bearer) {
            HttpRequest.Builder builder = base(path).GET();
            return send(builder, bearer);
        }

        Reply delete(String path, String bearer) {
            HttpRequest.Builder builder = base(path).DELETE();
            return send(builder, bearer);
        }

        Reply post(String path, String json, String bearer) {
            HttpRequest.Builder builder = base(path)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
            return send(builder, bearer);
        }

        private HttpRequest.Builder base(String path) {
            return HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(10));
        }

        private Reply send(HttpRequest.Builder builder, String bearer) {
            if (bearer != null) {
                builder.header("Authorization", "Bearer " + bearer);
            }
            try {
                HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
                return new Reply(response.statusCode(), response.body(), response.headers());
            } catch (IOException exception) {
                throw new IllegalStateException("The test HTTP call failed", exception);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("The test HTTP call was interrupted", exception);
            }
        }

        record Reply(int status, String body, HttpHeaders headers) {

            String text(String path) {
                Object value = JsonPath.read(body, path);
                return value == null ? null : value.toString();
            }

            List<Map<String, Object>> list(String path) {
                return JsonPath.parse(body).read(path);
            }

            boolean hasHeader(String name) {
                return headers.firstValue(name).filter(value -> !value.isBlank()).isPresent();
            }
        }
    }
}
