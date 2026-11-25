package com.omnisocials;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** {@code mention_author} on {@code inbox().reply()}: body and the {@code mention} answer. */
class InboxReplyMentionTest {

  @Test
  void replySendsMentionAuthorAndParsesMention() throws IOException {
    List<String> requests = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              String body =
                  new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
              requests.add(
                  exchange.getRequestMethod()
                      + " "
                      + exchange.getRequestURI().getRawPath()
                      + " "
                      + body);
              TestServer.respond(
                  exchange,
                  200,
                  "{\"data\":{\"id\":\"104970664\",\"text\":\"Jamie Rivera Thanks!\"},"
                      + "\"mention\":{\"status\":\"tagged\",\"name\":\"Jamie Rivera\","
                      + "\"message\":\"Facebook shows the name as a clickable tag.\"}}");
            })) {
      OmniSocials client =
          OmniSocials.builder().apiKey("omsk_test_key").baseUrl(server.baseUrl()).build();

      Map<String, Object> params = new LinkedHashMap<>();
      params.put("text", "Thanks!");
      params.put("message_id", "104970331");
      params.put("mention_author", true);
      JsonNode result = client.inbox().reply("fb_comment_1_2", params);

      assertEquals(
          "POST /inbox/conversations/fb_comment_1_2/reply "
              + "{\"text\":\"Thanks!\",\"message_id\":\"104970331\",\"mention_author\":true}",
          requests.get(0));
      assertEquals("tagged", result.get("mention").get("status").asText());
      assertEquals("Jamie Rivera", result.get("mention").get("name").asText());
    }
  }
}
