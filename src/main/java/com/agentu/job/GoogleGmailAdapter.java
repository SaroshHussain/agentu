package com.agentu.job;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.swing.text.MutableAttributeSet;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.parser.ParserDelegator;

import com.agentu.common.persistence.ConnectionService;
import com.agentu.google.GoogleWorkspaceApi;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

@Component
@Profile("google-oauth")
class GoogleGmailAdapter implements GmailAdapter {
    private static final String MESSAGES = "https://gmail.googleapis.com/gmail/v1/users/me/messages";
    private static final String JOB_QUERY = "newer_than:90d {internship hiring careers vacancy recruitment job}";
    private final GoogleWorkspaceApi google;

    GoogleGmailAdapter(GoogleWorkspaceApi google) {
        this.google = google;
    }

    @Override
    public List<Message> listMessages(UUID userId) {
        var uri = UriComponentsBuilder.fromUriString(MESSAGES)
                .queryParam("q", "{query}").queryParam("maxResults", 30)
                .encode().buildAndExpand(JOB_QUERY).toUri();
        var page = google.get(userId, ConnectionService.GMAIL, uri);
        var messages = new ArrayList<Message>();
        for (JsonNode item : page.path("messages")) {
            String id = item.path("id").asText();
            var messageUri = UriComponentsBuilder.fromUriString(MESSAGES)
                    .pathSegment("{id}").queryParam("format", "full").encode().buildAndExpand(id).toUri();
            JsonNode message = google.get(userId, ConnectionService.GMAIL, messageUri);
            JsonNode payload = message.path("payload");
            String subject = header(payload, "Subject");
            String body = bodyText(payload, "text/plain");
            if (body.isBlank()) {
                body = fromHtml(bodyText(payload, "text/html"));
            }
            if (body.isBlank()) {
                body = message.path("snippet").asText();
            }
            messages.add(new Message(id, subject, body.substring(0, Math.min(body.length(), 12_000)),
                    Instant.ofEpochMilli(message.path("internalDate").asLong()), header(payload, "From")));
        }
        return messages;
    }

    private static String header(JsonNode payload, String name) {
        for (JsonNode header : payload.path("headers")) {
            if (name.equalsIgnoreCase(header.path("name").asText())) {
                return header.path("value").asText();
            }
        }
        return "";
    }

    private static String bodyText(JsonNode part, String mimeType) {
        if (mimeType.equalsIgnoreCase(part.path("mimeType").asText())
                && part.path("filename").asText("").isBlank()) {
            String data = part.path("body").path("data").asText("");
            try {
                return new String(Base64.getUrlDecoder().decode(data), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException invalidEncoding) {
                return "";
            }
        }
        for (JsonNode child : part.path("parts")) {
            String text = bodyText(child, mimeType);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private static String fromHtml(String html) {
        if (html.isBlank()) {
            return "";
        }
        var text = new StringBuilder();
        try {
            new ParserDelegator().parse(new StringReader(html), new HTMLEditorKit.ParserCallback() {
                @Override
                public void handleText(char[] data, int position) {
                    text.append(data).append(' ');
                }

                @Override
                public void handleStartTag(HTML.Tag tag, MutableAttributeSet attrs, int position) {
                    if (tag == HTML.Tag.A && attrs.getAttribute(HTML.Attribute.HREF) instanceof String url
                            && url.startsWith("https://")) {
                        text.append(' ').append(url).append(' ');
                    }
                }
            }, true);
        } catch (IOException invalidHtml) {
            return "";
        }
        return text.toString();
    }
}
