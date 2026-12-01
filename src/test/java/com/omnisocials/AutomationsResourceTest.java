package com.omnisocials;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Automation results, one person's story, the events filter and outcome, and the link button
 * under the DM.
 */
class AutomationsResourceTest {

  private static final String RESULTS =
      "{\"data\":{\"period\":\"7d\",\"unit\":\"day\",\"time_zone\":\"Europe/Amsterdam\","
          + "\"steps\":{\"commented\":40,\"got_dm\":38,\"clicked\":17},\"comments\":null,"
          + "\"not_sent\":[{\"label\":\"Already got the DM\",\"outcome\":\"skipped\",\"count\":2}],"
          + "\"series\":[{\"day\":\"2026-11-23\",\"sent\":5,\"clicked\":3,\"commented\":7,"
          + "\"answered\":2,\"not_sent\":1,\"tapped\":6,\"got_link\":5,\"follow_ups\":4}],"
          + "\"posts\":[{\"post_id\":\"88123\",\"day\":\"2026-11-23\",\"platform\":\"instagram\","
          + "\"kind\":\"reel\",\"title\":\"Comment GUIDE\",\"thumbnail\":null}]}}";

  private static final String STORY =
      "{\"data\":{\"event_id\":\"5521\",\"event\":{\"id\":\"5521\",\"outcome\":\"sent\"},"
          + "\"kind\":\"comment\",\"said\":\"GUIDE please\",\"post\":{\"caption\":\"Comment GUIDE\","
          + "\"thumbnail\":null},\"dm\":{\"text\":\"Here is the guide\",\"button\":\"Get the guide\"},"
          + "\"messages\":[{\"id\":\"91\",\"direction\":\"outgoing\",\"text\":\"Here is the guide\","
          + "\"at\":\"2026-11-28T08:59:00Z\",\"automation\":true}]}}";

  @Test
  void resultsSendsThePeriodAndTimeZoneAndEncodesTheId() throws IOException {
    List<String> requests = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              requests.add(
                  exchange.getRequestMethod()
                      + " "
                      + exchange.getRequestURI().getRawPath()
                      + " "
                      + exchange.getRequestURI().getRawQuery());
              TestServer.respond(exchange, 200, RESULTS);
            })) {
      OmniSocials client =
          OmniSocials.builder().apiKey("omsk_test_key").baseUrl(server.baseUrl()).build();

      JsonNode results =
          client
              .automations()
              .results(
                  "a/b",
                  Params.builder().put("period", "7d").put("time_zone", "Europe/Amsterdam").build());
      client.automations().results("318");
      client.automations().results("318", Params.builder().put("period", "all").build());

      assertEquals(
          "GET /automations/a%2Fb/results period=7d&time_zone=Europe%2FAmsterdam", requests.get(0));
      assertEquals("GET /automations/318/results null", requests.get(1));
      assertEquals("GET /automations/318/results period=all", requests.get(2));

      JsonNode data = results.get("data");
      assertEquals(38, data.get("steps").get("got_dm").asInt());
      assertTrue(data.get("comments").isNull());
      assertEquals("skipped", data.get("not_sent").get(0).get("outcome").asText());
      assertEquals(3, data.get("series").get(0).get("clicked").asInt());
      assertEquals(7, data.get("series").get(0).get("commented").asInt());
      assertEquals(1, data.get("series").get(0).get("not_sent").asInt());
      assertEquals(4, data.get("series").get(0).get("follow_ups").asInt());
      assertEquals("88123", data.get("posts").get(0).get("post_id").asText());
      assertTrue(data.get("posts").get(0).get("thumbnail").isNull());
    }
  }

  @Test
  void eventStoryEncodesBothIds() throws IOException {
    List<String> requests = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              requests.add(
                  exchange.getRequestMethod()
                      + " "
                      + exchange.getRequestURI().getRawPath()
                      + " "
                      + exchange.getRequestURI().getRawQuery());
              TestServer.respond(exchange, 200, STORY);
            })) {
      OmniSocials client =
          OmniSocials.builder().apiKey("omsk_test_key").baseUrl(server.baseUrl()).build();

      JsonNode story = client.automations().eventStory("318", "5521");
      client.automations().eventStory("a/b", "5/6");

      assertEquals("GET /automations/318/events/5521/story null", requests.get(0));
      assertEquals("GET /automations/a%2Fb/events/5%2F6/story null", requests.get(1));

      JsonNode data = story.get("data");
      assertEquals("5521", data.get("event_id").asText());
      assertEquals("sent", data.get("event").get("outcome").asText());
      assertEquals("comment", data.get("kind").asText());
      assertEquals("Get the guide", data.get("dm").get("button").asText());
      assertEquals("outgoing", data.get("messages").get(0).get("direction").asText());
      assertTrue(data.get("messages").get(0).get("automation").asBoolean());
    }
  }

  @Test
  void eventStoryRefusesDotAndEmptyIds() throws IOException {
    List<String> requests = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              requests.add(exchange.getRequestURI().getRawPath());
              TestServer.respond(exchange, 200, STORY);
            })) {
      OmniSocials client =
          OmniSocials.builder()
              .apiKey("omsk_test_key")
              .baseUrl(server.baseUrl())
              .maxRetries(0)
              .build();

      for (String bad : new String[] {"", ".", ".."}) {
        IllegalArgumentException onId =
            assertThrows(
                IllegalArgumentException.class, () -> client.automations().eventStory(bad, "5521"));
        assertTrue(onId.getMessage().startsWith("Invalid request path"));
        IllegalArgumentException onEvent =
            assertThrows(
                IllegalArgumentException.class, () -> client.automations().eventStory("318", bad));
        assertTrue(onEvent.getMessage().startsWith("Invalid request path"));
      }
      assertTrue(requests.isEmpty());
    }
  }

  @Test
  void resultsRefusesDotAndEmptyIds() throws IOException {
    List<String> requests = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              requests.add(exchange.getRequestURI().getRawPath());
              TestServer.respond(exchange, 200, RESULTS);
            })) {
      OmniSocials client =
          OmniSocials.builder()
              .apiKey("omsk_test_key")
              .baseUrl(server.baseUrl())
              .maxRetries(0)
              .build();

      for (String bad : new String[] {"", ".", ".."}) {
        IllegalArgumentException error =
            assertThrows(IllegalArgumentException.class, () -> client.automations().results(bad));
        assertTrue(error.getMessage().startsWith("Invalid request path"));
      }
      assertTrue(requests.isEmpty());
    }
  }

  @Test
  void listEventsSendsTheFilterNextToTheOutcome() throws IOException {
    List<String> requests = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              requests.add(
                  exchange.getRequestURI().getRawPath()
                      + " "
                      + exchange.getRequestURI().getRawQuery());
              TestServer.respond(
                  exchange,
                  200,
                  "{\"data\":[{\"id\":\"7\",\"linked\":true,\"match\":{\"keyword\":\"link\","
                      + "\"word\":\"LINKS\"}}],\"counts\":{\"sent\":12,\"clicked\":5,\"answered\":2},"
                      + "\"pagination\":{\"total\":1,\"limit\":25,\"offset\":0}}");
            })) {
      OmniSocials client =
          OmniSocials.builder().apiKey("omsk_test_key").baseUrl(server.baseUrl()).build();

      JsonNode events =
          client
              .automations()
              .listEvents("318", Params.builder().put("outcome", "sent").put("filter", "clicked").build());
      client.automations().listEvents("318", Params.of("filter", "answered"));
      client.automations().listEvents("318", Params.of("outcome", "not_sent"));

      assertEquals("/automations/318/events outcome=sent&filter=clicked", requests.get(0));
      assertEquals("/automations/318/events filter=answered", requests.get(1));
      assertEquals("/automations/318/events outcome=not_sent", requests.get(2));
      assertEquals(5, events.get("counts").get("clicked").asInt());
      assertEquals("LINKS", events.get("data").get(0).get("match").get("word").asText());
    }
  }

  @Test
  void dmButtonIsSentAndANullRemovesIt() throws IOException {
    List<String> bodies = Collections.synchronizedList(new ArrayList<>());
    try (TestServer server =
        new TestServer(
            exchange -> {
              bodies.add(
                  exchange.getRequestMethod()
                      + " "
                      + exchange.getRequestURI().getRawPath()
                      + " "
                      + new String(
                          exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
              TestServer.respond(exchange, 200, "{\"data\":{\"id\":\"41\"}}");
            })) {
      OmniSocials client =
          OmniSocials.builder().apiKey("omsk_test_key").baseUrl(server.baseUrl()).build();

      client
          .automations()
          .create(
              Params.of(
                  "post_id",
                  "9",
                  "actions",
                  Params.of(
                      "dm",
                      Params.of(
                          "text",
                          "Here is the guide",
                          "button",
                          Params.of("title", "Get the guide", "url", "https://example.com/guide")))));
      client
          .automations()
          .update(
              "41",
              Params.of(
                  "actions", Params.of("dm", Params.builder().put("button", null).build())));

      assertEquals(
          "POST /automations {\"post_id\":\"9\",\"actions\":{\"dm\":{\"text\":\"Here is the guide\","
              + "\"button\":{\"title\":\"Get the guide\",\"url\":\"https://example.com/guide\"}}}}",
          bodies.get(0));
      assertEquals(
          "PATCH /automations/41 {\"actions\":{\"dm\":{\"button\":null}}}", bodies.get(1));
    }
  }
}
