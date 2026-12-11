package com.agentu;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

class FoundationTest {

    @Test
    void healthEndpointReportsAnAvailableBackend() throws Exception {
        try (var context = new SpringApplicationBuilder(AgentUApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:foundation",
                "--spring.jpa.hibernate.ddl-auto=create-drop");
             var client = HttpClient.newHttpClient()) {
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/health"))
                    .timeout(Duration.ofSeconds(5))
                    .build();

            var response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}");
        }
    }
}
