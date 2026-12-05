package com.omnisocials;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * One post's numbers since 2026-12-05: next to platforms, the post page's numbers (post, totals,
 * platform_totals, blocked_platforms, checks, last_checked_at, series) come back untouched.
 */
class PostResultsTest {

  private static final String ANSWER =
      "{\"data\":{\"post_id\":\"42\",\"platforms\":{\"instagram\":{\"platform\":\"instagram\",\"p"
          + "latform_post_id\":\"ig1\",\"metrics\":{\"views\":1000,\"likes\":40,\"comments\":5,\"shares"
          + "\":3},\"thread_parts\":1,\"collected_at\":\"2026-12-02T09:00:00Z\"},\"facebook\":{\"platfo"
          + "rm\":\"facebook\",\"platform_post_id\":\"fb1\",\"metrics\":{\"likes\":12},\"thread_parts\""
          + ":1,\"collected_at\":\"2026-12-01T11:00:09Z\"}},\"post\":{\"id\":\"42\",\"type\":\"reel\",\""
          + "text\":\"Five layouts for a calm feed\",\"picture\":\"https://cdn.example.com/cover.jpg\","
          + "\"video\":true,\"video_url\":null,\"channels\":[\"instagram\",\"facebook\"],\"published_at"
          + "\":\"2026-12-01T09:00:00.000Z\",\"app_url\":\"https://app.omnisocials.com/posts/42\",\"pos"
          + "t_urls\":{\"instagram\":\"https://www.instagram.com/reel/abc/\"}},\"totals\":{\"views\":10"
          + "00,\"likes\":52,\"comments\":5,\"shares\":3,\"engagements\":60,\"engagement_rate\":4.8},\""
          + "platform_totals\":{\"instagram\":{\"views\":1000,\"likes\":40,\"comments\":5,\"shares\":3,"
          + "\"engagements\":48,\"engagement_rate\":4.8},\"facebook\":{\"views\":0,\"likes\":12,\"comme"
          + "nts\":0,\"shares\":0,\"engagements\":12,\"engagement_rate\":0}},\"blocked_platforms\":[\"f"
          + "acebook\"],\"checks\":2,\"last_checked_at\":\"2026-12-02T09:00:00.000Z\",\"series\":[{\"ch"
          + "ecked_at\":\"2026-12-01T11:00:09.000Z\",\"views\":800,\"likes\":42,\"comments\":4,\"shares"
          + "\":0,\"engagements\":46,\"engagement_rate\":4.25,\"platforms\":{\"instagram\":{\"views\":8"
          + "00,\"likes\":30,\"comments\":4,\"shares\":0,\"engagements\":34},\"facebook\":{\"views\":0,"
          + "\"likes\":12,\"comments\":0,\"shares\":0,\"engagements\":12}}},{\"checked_at\":\"2026-12-0"
          + "2T09:00:00.000Z\",\"views\":1000,\"likes\":52,\"comments\":5,\"shares\":3,\"engagements\":"
          + "60,\"engagement_rate\":4.8,\"platforms\":{\"instagram\":{\"views\":1000,\"likes\":40,\"com"
          + "ments\":5,\"shares\":3,\"engagements\":48},\"facebook\":{\"views\":0,\"likes\":12,\"commen"
          + "ts\":0,\"shares\":0,\"engagements\":12}}}]}}";

  @Test
  void postReturnsThePostPageNumbers() throws IOException {
    List<String> requests = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
              TestServer.respond(exchange, 200, ANSWER);
            })) {
      OmniSocials client =
          OmniSocials.builder().apiKey("omsk_test_key").baseUrl(server.baseUrl()).build();

      JsonNode data = client.analytics().post("42").get("data");

      assertEquals("GET /analytics/posts/42", requests.get(0));
      assertEquals(1000, data.get("platforms").get("instagram").get("metrics").get("views").asInt());
      assertEquals("Five layouts for a calm feed", data.get("post").get("text").asText());
      assertTrue(data.get("post").get("video_url").isNull());
      assertEquals(1000, data.get("totals").get("views").asInt());
      assertEquals(4.8, data.get("totals").get("engagement_rate").asDouble());
      assertEquals(0, data.get("platform_totals").get("facebook").get("views").asInt());
      assertEquals("facebook", data.get("blocked_platforms").get(0).asText());
      assertEquals(2, data.get("checks").asInt());
      assertEquals("2026-12-02T09:00:00.000Z", data.get("last_checked_at").asText());
      JsonNode series = data.get("series");
      assertEquals(2, series.size());
      assertEquals(30, series.get(0).get("platforms").get("instagram").get("likes").asInt());
      ObjectNode last = series.get(series.size() - 1).deepCopy();
      last.remove("checked_at");
      last.remove("platforms");
      assertEquals(data.get("totals"), last);
    }
  }
}
