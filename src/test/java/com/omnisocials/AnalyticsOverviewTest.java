package com.omnisocials;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.omnisocials.errors.ValidationException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The overview of 2026-12-05: timezone and include_outside_posts in the query, and the app's
 * numbers (totals, period before, followers, series, top posts) in the answer.
 */
class AnalyticsOverviewTest {

  private static final String ANSWER =
      "{\"data\":{\"total_posts\":2,\"total_impressions\":1300,\"total_engagement\":51,"
          + "\"totals\":{\"posts\":2,\"impressions\":1300,\"reach\":null,\"engagements\":51,"
          + "\"link_clicks\":null,\"engagement_rate\":3.92},"
          + "\"previous_period\":{\"start_date\":\"2026-11-29\",\"end_date\":\"2026-11-30\","
          + "\"totals\":{\"posts\":1,\"impressions\":500}},"
          + "\"followers\":{\"total\":1030,\"change\":30,\"previous_change\":0},"
          + "\"series\":[{\"date\":\"2026-12-01\",\"posts\":1},{\"date\":\"2026-12-02\",\"posts\":1}],"
          + "\"top_posts\":[{\"id\":\"outside-77\",\"source\":\"outside\",\"text\":\"Made in the app\","
          + "\"impressions\":1000}],"
          + "\"timezone\":\"Europe/Amsterdam\",\"outside_posts_included\":false},"
          + "\"start_date\":\"2026-12-01\",\"end_date\":\"2026-12-02\",\"current_date\":\"2026-12-05\"}";

  @Test
  void overviewSendsTimezoneAndIncludeOutsidePostsAndReadsTheNewFields() throws IOException {
    List<String> requests = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              requests.add(
                  exchange.getRequestURI().getPath()
                      + "?"
                      + exchange.getRequestURI().getRawQuery());
              TestServer.respond(exchange, 200, ANSWER);
            })) {
      OmniSocials client =
          OmniSocials.builder().apiKey("omsk_test_key").baseUrl(server.baseUrl()).build();

      JsonNode result =
          client
              .analytics()
              .overview(
                  Params.builder()
                      .put("start_date", "2026-12-01")
                      .put("end_date", "2026-12-02")
                      .put("timezone", "Europe/Amsterdam")
                      .put("include_outside_posts", false)
                      .build());
      client.analytics().overview(Params.of("include_outside_posts", true));

      assertEquals(
          "/analytics/overview?start_date=2026-12-01&end_date=2026-12-02"
              + "&timezone=Europe%2FAmsterdam&include_outside_posts=false",
          requests.get(0));
      assertEquals("/analytics/overview?include_outside_posts=true", requests.get(1));

      JsonNode data = result.get("data");
      assertEquals(2, data.get("totals").get("posts").asInt());
      assertTrue(data.get("totals").get("reach").isNull());
      assertEquals(500, data.get("previous_period").get("totals").get("impressions").asInt());
      assertEquals(30, data.get("followers").get("change").asInt());
      assertEquals(2, data.get("series").size());
      assertEquals("outside", data.get("top_posts").get(0).get("source").asText());
      assertEquals("Europe/Amsterdam", data.get("timezone").asText());
      assertFalse(data.get("outside_posts_included").asBoolean());
      assertEquals("2026-12-01", result.get("start_date").asText());
    }
  }

  @Test
  void anUnknownTimezoneIsAValidationException() throws IOException {
    try (TestServer server =
        new TestServer(
            exchange ->
                TestServer.respond(
                    exchange,
                    400,
                    "{\"error\":{\"code\":\"invalid_timezone\",\"message\":\"Unknown"
                        + " timezone.\"}}"))) {
      OmniSocials client =
          OmniSocials.builder()
              .apiKey("omsk_test_key")
              .baseUrl(server.baseUrl())
              .maxRetries(0)
              .build();
      ValidationException e =
          assertThrows(
              ValidationException.class,
              () -> client.analytics().overview(Params.of("timezone", "Mars/Base")));
      assertEquals(400, e.getStatus());
      assertEquals("invalid_timezone", e.getCode());
    }
  }
}
