# OmniSocials Java SDK

The official Java SDK for OmniSocials: post, schedule, reply and report on 13 social platforms (Instagram, Facebook, LinkedIn, X, TikTok, YouTube, Threads, Pinterest, Bluesky, Mastodon, Google Business, Telegram and Discord) from one API. Guide: [omnisocials.com/sdk/java](https://omnisocials.com/sdk/java)

- Java 11+, built on `java.net.http.HttpClient`
- Single runtime dependency: Jackson (`jackson-databind`)
- Automatic retries with exponential backoff, configurable timeouts
- Rich exception hierarchy and a webhook signature verification helper

## Installation

> **Not on Maven Central yet.** The coordinates below work once the first Central release is out. Until then, build the jar from source: clone [github.com/OmniSocials/omnisocials-java](https://github.com/OmniSocials/omnisocials-java) and run `mvn install`, which puts it in your local Maven repository.

Maven:

```xml
<dependency>
  <groupId>com.omnisocials</groupId>
  <artifactId>omnisocials-java</artifactId>
  <version>0.23.0</version>
</dependency>
```

Gradle:

```groovy
implementation "com.omnisocials:omnisocials-java:0.23.0"
```

## Quickstart

```java
import com.omnisocials.OmniSocials;
import com.omnisocials.Params;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

OmniSocials client = OmniSocials.fromEnv(); // reads OMNISOCIALS_API_KEY
JsonNode post = client.posts().create(Params.builder()
    .put("content", "Hello from the SDK")
    .put("channels", List.of("instagram", "linkedin"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .build());
System.out.println(post.get("data").get("id").asText());
```

## Authentication

Create an API key in the OmniSocials app under **Settings -> API Keys**. Keys start with `omsk_live_`. There are no test keys and no test mode: every key works on your real connected accounts. To try things safely, leave out `scheduled_at` so the post stays a draft (a draft never publishes on its own), or use a separate workspace with test accounts.

The client reads `OMNISOCIALS_API_KEY` from the environment (`OmniSocials.fromEnv()` or a builder without `apiKey`), or you can pass it explicitly:

```java
OmniSocials client = OmniSocials.builder()
    .apiKey("omsk_live_...")
    .build();
```

Building a client without a key throws an `AuthenticationException` right away.

## Configuration

```java
import java.time.Duration;

OmniSocials client = OmniSocials.builder()
    .apiKey("omsk_live_...")
    .baseUrl("https://api.omnisocials.com/v1") // default
    .timeout(Duration.ofSeconds(30))           // per-request timeout (default 30s)
    .maxRetries(2)                             // retries on 429 / 5xx / network errors (default 2)
    .build();
```

Retries use exponential backoff (0.5s, 1s, 2s, ...) with jitter and honor the `Retry-After` header. Other 4xx responses are never retried. A call that can start or raise ad spend is retried on a 429 only (see [Ads](#ads)).

## Rate limits

The API allows **100 requests per minute** per API key. When you exceed it, the SDK retries automatically (respecting `Retry-After`); if retries are exhausted it throws a `RateLimitException` whose `getRetryAfter()` returns the seconds to wait.

## Return values and params

Methods return the parsed response body as-is (Jackson `JsonNode`): single items come back as `{ "data": {...} }`, lists as `{ "data": [...], "pagination": {...} }`, and some responses carry extra sibling keys (media uploads include `compatibility`, PDF uploads include `slides` and `media_ids`, post create and update answers can include `warnings`: `x_url_post_credits`, `image_fit` and `ignored_fields`). Endpoints that respond `204 No Content` (deletes) return `null`.

Request params are `Map<String, Object>`. Use the fluent `Params` helper, or any map you like:

```java
Map<String, Object> params = Params.builder()
    .put("content", "Hello")
    .put("channels", List.of("instagram"))
    .build();

// Shorthand for flat maps (null values allowed, unlike Map.of):
Map<String, Object> query = Params.of("platform", "instagram", "timezone", "Europe/Amsterdam");
```

## Posts

### Schedule a post

```java
JsonNode res = client.posts().create(Params.builder()
    .put("content", "New drop this Friday")
    .put("channels", List.of("instagram", "facebook", "linkedin"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .put("media_urls", List.of("https://example.com/teaser.jpg"))
    .build());
JsonNode post = res.get("data");
System.out.println(post.get("id").asText() + " " + post.get("status").asText());
```

Omit `scheduled_at` to create a draft. Use a map as `content` for per-platform captions:

```java
client.posts().create(Params.builder()
    .put("content", Params.of(
        "default", "New drop this Friday",
        "x", "New drop this Friday. RT to spread the word"))
    .put("channels", List.of("instagram", "x"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .build());
```

### Planned drafts

Put `draft` `true` next to `scheduled_at` to store the post as a draft that keeps its time. It shows on the dashboard calendar at that slot with a dashed outline and the scheduler never publishes it: a person schedules it from the composer, or you do with `update` and `draft` `false`. Use it when an agent proposes a slot that a human should confirm. A draft is not allowed with `publish_now` or `approval_workflow_id` (`400 validation_error`). On `update`, `draft` `false` without `scheduled_at` is a `400 validation_error` when the draft has no time or its time is in the past (pass a new `scheduled_at` then), and `draft` `true` on a scheduled post unschedules it while keeping the time.

```java
JsonNode proposal = client.posts().create(Params.builder()
    .put("content", "Proposed for Friday morning")
    .put("channels", List.of("instagram", "linkedin"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .put("draft", true)
    .build()).get("data");
System.out.println(proposal.get("status").asText() + " " + proposal.get("schedule_at").asText()); // draft, the time is kept

// The human agrees: schedule it at the time it already carries
client.posts().update(proposal.get("id").asText(), Params.of("draft", false));
```

### Comment-to-DM automations

Answer a keyword in an Instagram comment with a DM, once per person, with an optional public reply under the comment. Put `comment_dm_automation` on `create` (Instagram must be in `channels`) and the automation is bound to that post; it starts listening once the post is live. Needs the opt-in `automations:write` scope on the key. `client.automations()` manages the automations themselves (`list`, `get`, `create`, `update`, `delete`) and reads their activity, results and one person's story (`listEvents`, `results`, `eventStory`, `automations:read`). On `update`, `comment_dm_automation` as a map replaces the post's automation and an explicit `null` (`Params.builder().put("comment_dm_automation", null)`) removes it. Instagram rules: one private reply per comment, within 7 days; OmniSocials caps sends at 700 DMs an hour per account, and an answer over the cap waits in a queue for up to a day.

```java
JsonNode post = client.posts().create(Params.builder()
    .put("content", "Comment GUIDE and I will send you the link")
    .put("channels", List.of("instagram"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .put("media_urls", List.of("https://example.com/guide-cover.jpg"))
    .put("comment_dm_automation", Params.builder()
        .put("trigger", Params.of("keywords", List.of("guide"), "match", "word"))
        .put("actions", Params.of(
            "dm", Params.of("text", "Here is the guide: https://example.com/guide"),
            "public_reply", Params.of("enabled", true, "variations", List.of("Sent you a DM!", "Check your inbox"))))
        .put("limits", Params.of("max_sends", 500))
        .build())
    .build()).get("data");
String automationId = post.get("comment_dm_automation").get("id").asText();

// Later: who was answered, and why someone was skipped
JsonNode events = client.automations().listEvents(automationId, Params.of("outcome", "sent"));
System.out.println(events.get("counts")); // {"sent":12,"skipped":3}
for (JsonNode event : events.get("data")) {
  System.out.println(event.get("person").get("username").asText() + " " + event.get("outcome").asText());
}
```

The events response is `data`, `counts` and `pagination`, not the plain list: `counts` is the number of events per outcome (`sent`, `skipped`, `failed`, `pending`, `queued`, `opted_out`, `waiting`). An automation can also listen on a post published outside OmniSocials (`client.automations().create(...)` with `instagram_media_id`), on the next post the workspace publishes (`trigger` with `scope` `next_post`) or on every post (`scope` `any`), and on DMs and story replies (`kinds` `["dm", "story_reply"]`).

Follow first (`follow_gate` in the actions, Instagram only) sends the link only to people who follow the account. On a comment the private reply is a first message with one button; a tap makes OmniSocials ask Instagram whether the person follows. A follower gets the DM text, anyone else gets the `not_following` message with its button, and every later tap checks again. A DM or a story reply is checked at once. When Instagram gives no answer the link goes out anyway. Texts hold 640 characters and buttons 20; leave them out for the defaults. A person who has not followed yet is an event with outcome `waiting` and a `follow_gate` object (`state`, `taps`, `followed`, `checked`, `after_ask`); `stats.followed` counts the people who followed after the ask. `enabled` `true` on a Facebook or X automation is a `400 follow_gate_instagram_only`.

```java
client.automations().update(automationId, Params.of("actions", Params.of(
    "dm", Params.of("text", "Here is the guide: https://example.com/guide"),
    "follow_gate", Params.of(
        "enabled", true,
        "first_message", Params.of("text", "Tap the button and I'll send you the link 👇", "button", "Send me the link"),
        "not_following", Params.of("text", "Almost there! Follow @yourbrand first, then tap the button again.", "button", "I follow now")))));
```

A follow-up (`follow_up` in the actions, Instagram and Facebook) sends one more DM `delay_hours` (1 to 23, default 23) after the answer went out, with an optional link `button`. Meta allows an automatic message only within 24 hours after the person's last DM, button tap or quick reply; the comment and the private reply do not open that window. So on an Instagram comment with Follow first off the first DM becomes a tap step, a short text with one button (`tap`, default "Tap the button and I'll send you the link 👇" / "Send me the link"), and the tap sends the DM text. Until the tap the event is `waiting` with `follow_gate.mode` `tap`; people who never tap get no link and no follow-up. With Follow first on, its own tap is the tap; DM and story reply triggers need none. A Facebook comment answer has no button, so only people who answer the DM in Messenger get the follow-up. At send time it is skipped when the automation is off, the person said stop, your team answered by hand or the window closed: each event's `follow_up` object carries `state`, `due_at`, `sent_at` and `reason` / `reason_label`, and `stats.follow_ups_sent` / `stats.follow_ups_skipped` count them. `null`, `false` or `enabled` `false` turns it off and keeps the texts; on `update` it merges (`button` `null`, through `Params.builder().put("button", null)`, removes the button). `enabled` `true` on an X automation is a `400 follow_up_not_supported`.

```java
client.automations().update(automationId, Params.of("actions", Params.of(
    "dm", Params.of("text", "Here is the guide: https://example.com/guide"),
    "follow_up", Params.of(
        "enabled", true,
        "text", "Did the guide help? Book a free call if you want a hand.",
        "delay_hours", 23,
        "button", Params.of("title", "Book a call", "url", "https://example.com/call")))));
```

The DM itself can carry a link button (`button` in the `dm` map, Instagram and Facebook): `title` 1 to 20 characters, `url` an https:// address of up to 900 characters (an http:// address is a `400 validation_error`; the answer carries the parsed address, so a space becomes `%20`). With a button the DM text holds 640 characters (else 1000). Instagram shows the button on every answer; Facebook on a DM answer in Messenger, while a Facebook comment answer carries the address on its own line under the text instead (that one is not counted). The button opens a short link on OmniSocials that counts the tap and forwards to your address (for 60 days after the DM and while your organisation has a plan; a link checker never counts), so `stats.linked` and `stats.clicked` say how many answers had a button and how many were tapped (the follow-up's button is counted the same way when its address starts with https://, in `stats.follow_up_clicks`); a link written in the DM text itself is never rewritten or counted. `stats.answered` counts the people who wrote back within 7 days. On `update` a `dm` without `button` keeps the stored one, and `button` `null` (through `Params.builder().put("button", null)`) removes it and keeps the text. X has no buttons in DMs: a button there is a `400 dm_button_not_supported`.

```java
client.automations().create(Params.of(
    "post_id", "9123",
    "trigger", Params.of("keywords", List.of("guide")),
    "actions", Params.of(
        "dm", Params.of(
            "text", "Here is the guide 👇",
            "button", Params.of("title", "Get the guide", "url", "https://example.com/guide")))));
```

`results` shows how an automation did over the last 7 or 30 days (`period` `7d`, `30d`, the default, or `all`): the people at each step (`steps`: commented, got the DM, tapped, got the link, clicked the link, wrote back, and more), why people got no DM (`not_sent`), one count per step per day (`series`: sent, clicked, commented, answered, not_sent, tapped, got_link, follow_ups; counted in `time_zone`; per week from Monday for `all`) and the posts that went live in the period (`posts`, at most 9, oldest first). `listEvents` takes `filter` `clicked` (tapped the link button) or `answered` (wrote back), and `outcome` `not_sent` (skipped and failed together); its `counts` carry `clicked` and `answered` too; each event has `linked`, `clicked_at`, `replied_at` and `match` (the keyword and the form it was written in, such as "link" as "LINKS", or `null`).

```java
JsonNode results = client.automations().results(automationId,
    Params.of("period", "7d", "time_zone", "Europe/Amsterdam")).get("data");
System.out.println(results.get("steps").get("got_dm") + " got the DM, "
    + results.get("steps").get("clicked") + " tapped the link");
for (JsonNode day : results.get("series")) {
  System.out.println(day.get("day").asText() + ": " + day.get("sent") + " sent, " + day.get("clicked") + " clicked");
}

JsonNode clicked = client.automations().listEvents(automationId, Params.of("filter", "clicked"));
```

`eventStory` reads one person's whole story: the event, what they wrote (`said`), the post they commented on, the automation's DM and the DM conversation from the comment to 8 days later (`messages`). `messages`, and `said` on a DM or story reply, are `null` unless the key has `inbox:read`.

```java
String eventId = clicked.get("data").get(0).get("id").asText();
JsonNode story = client.automations().eventStory(automationId, eventId).get("data");
System.out.println(story.get("kind").asText() + ": " + story.get("said").asText());
for (JsonNode m : story.get("messages")) {
  System.out.println(m.get("at").asText() + " " + m.get("direction").asText() + ": " + m.get("text").asText());
}
```

Keywords with `match` `word` (the default) also catch the forms people write: capitals, accents and fancy letters, longer letter runs ("guideee"), a plural or common ending ("guides"). A keyword never matches inside another word ("linkedin" does not match "link"), and typos do not match.

A Facebook Page works the same way, and the DM lands in Messenger: put `platform` `facebook` in the `client.automations().create(...)` params, or `facebook_post_id` for a Page post published outside OmniSocials. On a post, `platforms` `["instagram", "facebook"]` inside `comment_dm_automation` makes one automation per channel with the same keywords and DM. Facebook has no story replies.

On X, put `platform` `x` and `trigger` `Map.of("kinds", List.of("dm"), "keywords", List.of("guide"))` in the create params: the X account answers a keyword in a DM, once per person, and every answer ends with "Reply STOP to stop automatic messages." An active X automation needs X DMs on for the workspace (`409 x_dms_off`; `status` `paused` always saves). An answer over the send cap waits in a queue (`queued`) for up to an hour.

### Publish immediately

```java
client.posts().createAndPublish(Params.builder()
    .put("content", "Going live right now")
    .put("channels", List.of("x", "bluesky"))
    .build());
```

### Per-media alt text

Every `media_urls` / `media_ids` entry accepts either a plain string or a map with an `alt` accessibility description (max 1500 chars). Alt text is delivered to Mastodon (media description), Bluesky (embed alt), X (photos and GIFs), Pinterest (pin alt text), Instagram (images), and LinkedIn (images). Strings and maps can be mixed, and the same shape works in per-platform maps and `thread_parts` media.

```java
client.posts().create(Params.builder()
    .put("content", "Sunrise over the harbor")
    .put("channels", List.of("mastodon", "bluesky"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .put("media_urls", List.of(Params.of(
        "url", "https://example.com/harbor.jpg",
        "alt", "A small sailboat crossing a calm harbor at sunrise, sky in deep orange")))
    .build());
```

### Post with platform-specific options

```java
client.posts().create(Params.builder()
    .put("content", "Behind the scenes of our summer shoot")
    .put("channels", List.of("instagram", "youtube", "x"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .put("media_urls", List.of("https://example.com/bts.mp4"))
    .put("instagram", Params.of("share_to_feed", true))
    .put("youtube", Params.of("title", "Summer shoot BTS", "privacy", "public"))
    .put("x", Params.of("reply_settings", "following", "made_with_ai", false))
    .build());
```

### Telegram channels and groups

`telegram` is a channel or group the workspace connected in OmniSocials; the OmniSocials bot posts to it. The `telegram` options: `silent`, `link_preview`, `pin`, `protect_content`, `spoiler` and `caption_above_media` (booleans), up to 3 `buttons` (`{ text, url }`, not on an album or a poll), a native `poll` (2 to 12 options of up to 100 characters, `open_period` 5 to 2628000 seconds, `multiple`; the post text is the question, max 300 characters, no media) and `first_comment` (a reply under the post). Text up to 4,096 characters; with media, text over 1,024 characters is sent as a reply under the media. Albums hold up to 10 photos and videos, files up to 50 MB, no Stories. Once sent, the post's `telegram.result` carries the message ids and the link. Telegram gives bots no view counts: analytics carry the reactions and the poll votes.

```java
client.posts().create(Params.builder()
    .put("content", "The new collection is live. Tap the button to shop.")
    .put("channels", List.of("telegram"))
    .put("scheduled_at", "2026-11-02T09:00:00Z")
    .put("media_urls", List.of("https://example.com/collection.jpg"))
    .put("telegram", Params.of(
        "silent", true,
        "pin", true,
        "buttons", List.of(Params.of("text", "Shop now", "url", "https://example.com/shop")),
        "first_comment", "Questions? Reply to this message."))
    .build());

// A native poll: the text is the question.
client.posts().create(Params.builder()
    .put("content", "Which day suits the live Q&A?")
    .put("channels", List.of("telegram"))
    .put("telegram", Params.of("poll", Params.of(
        "options", List.of("Tuesday", "Thursday", "Saturday"),
        "open_period", 86400)))
    .build());
```

### Discord channels

`discord` is one Discord channel the workspace connected in OmniSocials; the post goes out through the channel's incoming webhook and shows the webhook's name and picture. The `discord` options: `silent`, `link_preview` (default on), `allow_mentions` (default off, so @everyone, @here, role and user mentions show as text and ping nobody) and `spoiler` (booleans), `thread_name` (the post title in a forum or media channel, 1 to 100 characters), up to 5 `buttons` (`{ text, url }`, one row, not with a poll) and a native `poll` (2 to 10 options of up to 55 characters, `duration_hours` 1 to 768, default 24, `multiple`; the post text is the question, max 300 characters, no media). Text up to 2,000 characters. Up to 10 images, GIFs and videos per message; a video or GIF over Discord's 20 MB attachment limit is sent as a link in the text. No Stories. Once sent, the post's `discord.result` carries the message id and the link. Discord gives webhooks no view counts: analytics carry the reactions and the poll votes.

```java
client.posts().create(Params.builder()
    .put("content", "Patch 2.4 is out. Read the notes below.")
    .put("channels", List.of("discord"))
    .put("scheduled_at", "2026-11-02T09:00:00Z")
    .put("media_urls", List.of("https://example.com/patch-notes.png"))
    .put("discord", Params.of(
        "silent", true,
        "buttons", List.of(Params.of("text", "Patch notes", "url", "https://example.com/patch-2-4"))))
    .build());

// A native poll: the text is the question.
client.posts().create(Params.builder()
    .put("content", "Which mode do we test next?")
    .put("channels", List.of("discord"))
    .put("discord", Params.of("poll", Params.of(
        "options", List.of("Ranked", "Co-op", "Arena"),
        "duration_hours", 48)))
    .build());
```

### Chained threads (X, Bluesky, Mastodon, Threads)

Provide 2 to 25 `thread_parts` to publish a chained thread instead of a single tweet. Each part is capped at 280 characters (25,000 for X Premium/Premium+ accounts) and can carry its own media (`media_ids` / `media_urls`). The same `thread_parts` shape works for `bluesky` (300 chars per part), `mastodon` (500 chars per part) and `threads` (Meta Threads: 2 to 25 parts, 500 characters per part, up to 10 media per part; parts after the first publish as replies to the previous part, and the Threads caption is taken from part 1).

```java
client.posts().create(Params.builder()
    .put("content", "How we grew to 10k followers in 90 days")
    .put("channels", List.of("x"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .put("x", Params.of("thread_parts", List.of(
        Params.of("text", "How we grew to 10k followers in 90 days. A thread:"),
        Params.of("text", "1. We posted every single day, even when it felt pointless."),
        Params.of("text", "2. We replied to every comment within an hour."),
        Params.of("text", "3. Full breakdown on our blog. Link in bio."))))
    .build());
```

```java
// Meta Threads chain with a carousel on the first part
client.posts().create(Params.builder()
    .put("content", "Behind the scenes of our summer shoot")
    .put("channels", List.of("threads"))
    .put("threads", Params.of("thread_parts", List.of(
        Params.of(
            "text", "Behind the scenes of our summer shoot. A few highlights:",
            "media_urls", List.of("https://example.com/shoot-1.jpg", "https://example.com/shoot-2.jpg")),
        Params.of("text", "Day one: scouting locations at sunrise."),
        Params.of("text", "Day two: the full crew, 14 hours, zero regrets."))))
    .build());
```

On update, pass an explicit `thread_parts` of `null` to clear thread mode (revert to a single post); omit it to leave the existing thread untouched. `Params.builder().put("thread_parts", null)` keeps the key and serializes it as JSON null. The same applies to `bluesky`, `mastodon` and `threads`.

Threads posts can also carry a location tag: put `location_id` inside the `threads` map with an id from `client.locations().search(Params.of("platform", "threads", "q", "..."))` (see Locations below). On a multi-post thread the tag is applied to part 1, and on update an explicit `location_id` of `null` inside `threads` clears it. Threads location tagging is currently rolling out; until Meta approves the permissions it is disabled on production and calls return a clear error.

Threads posts can carry a topic too: put `topic_tag` inside the `threads` map, for example `Params.of("topic_tag", "Build in public")`. Unlike a #tag in the text, a topic can hold spaces. 1 to 50 characters, no period and no ampersand; a leading `#` is dropped. On a multi-post thread the topic is applied to part 1, and on update an explicit `topic_tag` of `null` inside `threads` removes it.

### X link posts use credits

X bills API posts whose text contains a URL at a premium, and OmniSocials passes that fee through as prepaid credits (20 credits per URL-containing tweet; threads billed per part with a link). When a create targets X and the text contains a URL, the response carries a top-level `warnings` array (a sibling of `data`):

```java
JsonNode res = client.posts().create(Params.of(
    "content", "Read the full story: https://example.com/post",
    "channels", List.of("x")));
for (JsonNode warning : res.path("warnings")) {
  if ("x_url_post_credits".equals(warning.path("code").asText())) {
    System.out.println(warning.path("credits_required").asInt());
  }
}
```

From `enforce_from` (2026-08-14) the balance is checked at publish time, but credits are only deducted after the post successfully publishes (a failed publish is never charged). If the balance can't cover it, only the X target fails (other platforms publish normally); top up in the dashboard under Settings -> Organisation -> Billing -> Credits, then call `posts().retry(id)`. Posts without links and media on X stay free. X statistics use credits too, at X's price (see [X statistics use credits](#x-statistics-use-credits)). `client.credits().get()` reads the balance; top-ups are made in the dashboard.

From 2026-08-14, scheduling an X link post can also be refused up front, before the request is accepted: every scheduled X link post reserves its cost, and a `create`, `update`, or `publish` call that would push the company's total reserved credits past its balance throws an `ApiException` with status `402` and code `x_credits_insufficient`, whose body carries `error.details.credits_required`, `credits_balance`, and `credits_reserved`. Drafts are never gated, and posts scheduled to publish before 2026-08-14 are never gated either.

### List, get, update, publish, retry, delete

```java
JsonNode page = client.posts().list(Params.of("status", "scheduled", "limit", 50));
String id = page.get("data").get(0).get("id").asText();

client.posts().get(id);
client.posts().update(id, Params.of("scheduled_at", "2026-08-02T10:00:00Z"));
client.posts().publish(id);  // publish a draft/scheduled post now
client.posts().retry(id);    // retry only the failed platforms of a failed/warning post
client.posts().delete(id);   // returns null (204)
```

`retry` re-publishes only the platforms that failed, on the same post; platforms that already succeeded are never posted again. It is asynchronous: a 200 means the retry is queued, so poll `get` for the outcome. Max 3 retries per platform.

These calls throw a 409 `ApiException` and change nothing when the post is not in a state for them:

- `post_publishing`: `update` or `delete` while the post is publishing (status `posting`) or a retry publishes one of its channels. Poll `get` until the status is `published`, `warning` or `failed`. An `update` with only `tags` still works.
- `review_required`: changes were requested on the post (`approval_status` `rejected`), so `publish`, or an `update` that would schedule it, is refused. It needs a new review: create it again with `approval_workflow_id`. Saving it as a draft works.
- `retry_in_progress`: `retry` while another retry of the post runs.
- `media_processing`: a media id in `create`, `createAndPublish` or `update` is still processing. Wait until `client.media().get(id)` says `ready`, then send the same request again. A file whose processing failed answers `400 invalid_media`: upload it again.

### Approve or reject a post

```java
import com.omnisocials.errors.ApiException;

// Read the step you review first, then name it on the decision.
JsonNode review = client.posts().getApproval(id).get("data");
Integer step = review.path("current_step").isInt() ? review.get("current_step").asInt() : null;

try {
  client.posts().approve(id, step); // approve the step you reviewed
  // or: reject and stop the workflow (comment optional, pass null)
  // client.posts().reject(id, "Wrong CTA link, please fix.", step);
} catch (ApiException e) {
  if (!"step_changed".equals(e.getCode())) {
    throw e;
  }
  // Somebody decided since you read it: nothing was decided. Read the approval again.
  System.out.println("The review is on step " + e.getBody().path("error").path("current_step_order").asInt());
}
```

Only works on a post with `approval_status: "pending"` (`status: "in_approval"`). Both act on behalf of the user who owns the API key, who must be a listed approver for the workflow's CURRENT step. Steps approve in order, so being an approver on a later step is not enough yet (throws a `PermissionDeniedException` with code `forbidden`). Approving the last step finalizes the post (`scheduled` or `posting`); rejecting stops the whole workflow immediately, not just the current step.

The step (`Integer`, `null` leaves it out) is optional: the `current_step` of `getApproval`. When the review is on another step now (somebody decided since you read it, or a retried call already went through), nothing is decided and the call throws a 409 `ApiException` with code `step_changed` and `error.current_step_order`, the step the review is on now. Without it the call acts on whatever step is current, so a retry after a timeout could approve the next step too. `approve(id)`, `reject(id)` and `reject(id, comment)` still work.

### Read the approval review

```java
JsonNode review = client.posts().getApproval(id).get("data");
if ("rejected".equals(review.get("status").asText())) {
  JsonNode rejection = review.get("rejection");
  System.out.println("Rejected by " + rejection.get("by").get("name").asText()
      + ": " + rejection.get("reason").asText());
}
for (JsonNode step : review.get("steps")) {
  System.out.println(step.get("order").asInt() + " " + step.get("name").asText() + " " + step.get("status").asText());
}
```

`getApproval` returns the review of a post that went through an approval workflow: `status` (`none`, `pending`, `approved`, `rejected`), the `workflow`, who requested it and when, `current_step` (the step the post waits on, null when the review ended), every step with its approvers and their decisions, the `rejection` (`by`, `reason`, `at`, `step`; null when nobody rejected) and the `comments` thread, oldest first. A post without an approval workflow returns `status: "none"` with empty `steps` and `comments`. Read-only; needs the `posts:read` scope.

### Recent platform posts

Fetch recent posts live from the connected platform APIs, including content published outside OmniSocials. Useful for brand-new workspaces where `list()` is empty. Requires the `analytics:read` scope. Each record includes `duration_seconds` (integer, nullable): the video length in whole seconds where the platform reports it — currently TikTok and YouTube; `null` for images and for platforms that don't expose it.

```java
JsonNode recent = client.posts().recentPlatform(
    Params.of("limit", 10, "platforms", List.of("instagram", "x")));
```

## Media

### Upload from a URL (recommended, up to 1GB)

```java
JsonNode upload = client.media().uploadFromUrl(Params.builder()
    .put("url", "https://example.com/launch-video.mp4")
    .put("name", "launch-video-v2")
    .put("folder", "Campaigns")
    .build());
System.out.println(upload.get("data").get("id").asText());
System.out.println(upload.get("compatibility"));
```

Videos over 100MB are processed in the background and come back with status `"processing"`; when such a file cannot be queued, the call throws a 503 `processing_unavailable` (send the same request again in a minute). Every upload response includes a `compatibility` block listing connected platforms that would reject the file.

### Upload a local file (multipart)

```java
import java.nio.file.Path;

// From a path (filename and content type detected from the file)
JsonNode res = client.media().upload(Path.of("photos/product.jpg"), Params.of("name", "product-hero"));

// Or from bytes + filename
byte[] bytes = java.nio.file.Files.readAllBytes(Path.of("photos/product.jpg"));
client.media().upload(bytes, "product.jpg");
```

Direct multipart uploads are capped at 100MB by the CDN; use `uploadFromUrl` or the presigned flow below for bigger files.

### Upload from base64

```java
client.media().uploadFromBase64(Params.builder()
    .put("data", base64String) // no data URI prefix
    .put("mime_type", "image/png")
    .put("filename", "chart.png")
    .build());
```

### PDF carousels

Uploading a PDF rasterizes it into one image slide per page (max 20). The response carries `slides` and `media_ids` alongside `data` (the first slide). Pass ALL of `media_ids`, in order, to `posts().create` to post the deck as a carousel (on LinkedIn a native swipeable document made from the original PDF file, which is kept so text and links stay intact; an image carousel elsewhere). To keep the PDF as ONE library item instead of one item per page, pass `pdf_mode` = `"document"`: the response then has a single `data` item of type `document` (its page images in `pdf.pages`) and `media_ids` holds that one id, which expands into every page at post time.

```java
JsonNode pdf = client.media().uploadFromUrl(Params.of("url", "https://example.com/deck.pdf"));
client.posts().create(Params.builder()
    .put("content", "Our Q3 strategy deck")
    .put("channels", List.of("linkedin"))
    .put("media_ids", pdf.get("media_ids"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .build());
```

### Presigned uploads for large files (up to 1GB)

`createUploadUrl()` mints a one-time upload URL. POST the file to it as multipart form data (field name `file`) within `expires_in_seconds` (600s); the second request needs no auth headers because the single-use token is in the URL. The response of that second request is the created media item (or `media_ids` for a PDF).

```java
JsonNode minted = client.media().createUploadUrl();
String uploadUrl = minted.get("upload_url").asText();
// POST the file to uploadUrl with any HTTP client (multipart field name: "file").
```

### Preflight compatibility check

Check a file against the workspace's connected platforms before uploading. Provide one of `url`, `media_id`, or `size_bytes` + `mime`.

```java
client.media().check(Params.of("url", "https://example.com/huge.mov"));
client.media().check(Params.of("size_bytes", 300_000_000, "mime", "video/quicktime"));
```

### List, get, rename, move, delete

```java
JsonNode items = client.media().list(Params.of("search", "hero", "limit", 20));
String mediaId = items.get("data").get(0).get("id").asText();

client.media().update(mediaId, Params.of("name", "hero-v2", "folder_id", "12"));
client.media().get(mediaId);
client.media().delete(mediaId); // 409 media_in_use if attached to a scheduled post
```

## Folders

```java
JsonNode folders = client.folders().list(); // flat; build the tree via parent_id
JsonNode folder = client.folders().create(Params.of("name", "Campaigns"));
String folderId = folder.get("data").get("id").asText();

client.folders().update(folderId, Params.of("name", "Campaigns 2026"));
client.folders().delete(folderId); // files move to root, subfolders move up
```

## Hashtag Sets

Save reusable hashtag groups and apply them to posts at create time. Uses the `posts:read` / `posts:write` scopes.

```java
JsonNode set = client.hashtagSets().create(Params.of(
    "name", "Launch",
    "hashtags", List.of("saas", "buildinpublic", "startup") // or one string: "#saas #buildinpublic #startup"
));
String setId = set.get("data").get("id").asText();
System.out.println(set.get("data").get("preview").asText()); // "#saas #buildinpublic #startup"

client.hashtagSets().list();
client.hashtagSets().get(setId);
client.hashtagSets().update(setId, Params.of("hashtags", List.of("saas", "founder"))); // replaces the full list
client.hashtagSets().delete(setId); // returns null (204)
```

Apply a set when creating a post with `hashtag_set` (the set name, case-insensitive) or `hashtag_set_id`. The set is applied once at create time and tags already in the caption are skipped. `hashtag_placement` is `"caption_append"` (default) or `"first_comment"`, and `hashtag_platforms` restricts the hashtags to a subset of the post's channels. Instagram's 30-hashtag cap returns error code `hashtag_limit_exceeded`.

```java
client.posts().create(Params.builder()
    .put("content", "Launch day!")
    .put("channels", List.of("instagram", "x"))
    .put("scheduled_at", "2026-08-01T09:00:00Z")
    .put("hashtag_set", "Launch")
    .put("hashtag_placement", "first_comment")
    .put("hashtag_platforms", List.of("instagram"))
    .build());
```

## Post tags

Tags are your workspace's own labels for posts (a hook style, a format), to filter and compare posts in Analytics. They never go to a platform. Uses the `posts:read` / `posts:write` scopes; the comparison uses `analytics:read`.

```java
JsonNode tag = client.tags().create(Params.of("name", "Question", "color", "blue")); // color optional
long tagId = tag.get("data").get("id").asLong();

client.tags().list();
client.tags().update(tagId, Params.of("name", "Question hook")); // name and/or color
client.tags().delete(tagId); // { data: { tag, posts_untagged } }, the posts stay

// Tag up to 500 posts at once, published ones included. Items are tag ids or names;
// a new name in add or set becomes a tag. set replaces a post's tags.
JsonNode applied = client.tags().apply(Params.builder()
    .put("post_ids", List.of("1024", "1025"))
    .put("add", List.of("Question"))
    .put("remove", List.of(tagId))
    .build());
System.out.println(applied.get("data").get("not_found")); // ids that are not posts of this workspace

// Set tags on a post (ids or names, at most 20). On update, null or an empty list removes them.
client.posts().create(Params.builder()
    .put("content", "Would you post this?")
    .put("channels", List.of("tiktok"))
    .put("tags", List.of("Question", "Talking head"))
    .build());
client.posts().update(postId, Params.of("tags", List.of("Question"))); // works on published posts too

// Filter by tag (an id or name, comma separated = any of them)
client.posts().list(Params.of("tag", "Question"));
client.analytics().overview(Params.of("period", "30d", "tag", "Question"));

// How each tag did against your normal (default: the last 90 days)
JsonNode compare = client.analytics().tags(Params.of("platform", "tiktok", "min_posts", 5));
for (JsonNode row : compare.get("data").get("tags")) {
  System.out.println(row.get("tag").get("name").asText() + " " + row.get("vs_normal")); // 0.38 = 38% above
}
```

Each post carries `tags` (the tag objects) and `trial_reel` (`{ "strategy": "MANUAL" | "SS_PERFORMANCE" }` for an Instagram Trial Reel, else `null`); `analytics().posts(ids)` items carry both too. Error codes: `tag_not_found` (404), `tag_exists` (409, the existing tag is in `error.tag`), `tag_limit_reached` (409, at most 200 tags per workspace), `invalid_tag_name`, `invalid_tag_color`, `invalid_tags`, `invalid_post_ids`, `too_many_posts`, `too_many_tags` (400).

## Accounts

```java
JsonNode accounts = client.accounts().list();
for (JsonNode account : accounts.get("data")) {
  System.out.println(account.get("platform").asText() + " " + account.get("username").asText());
  if (account.path("needs_reconnect").asBoolean(false)) {
    System.out.println("  needs a reconnect: " + account.path("reauth_reason").asText());
  }
}
client.accounts().get(accounts.get("data").get(0).get("id").asText());
```

`status` is `active` or `needs_reconnect` (the token was revoked or expired; Bluesky also when its sign-in could not be renewed). Posts to a `needs_reconnect` account fail until it is reconnected in the OmniSocials app. OmniSocials Connect customer workspaces can also show `pick_pending` (Facebook, Connect customers only: no Page chosen yet).

An X account also carries `x_statistics` (`posts`, `followers`, `post_schedule`, `source`, `billing`, `state`, `paused_reason`): how often OmniSocials reads its X statistics and who pays. `client.accounts().updateXStatistics(id, Map)` changes it; see [X statistics use credits](#x-statistics-use-credits).

## Analytics

```java
// One post: every metric per platform, and the numbers of the post page
JsonNode stats = client.analytics().post("post_id");
System.out.println(stats.get("data").get("platforms").path("instagram").path("metrics"));
System.out.println(stats.get("data").get("totals").get("views").asLong() + " views after "
    + stats.get("data").get("checks").asInt() + " checks");
for (JsonNode check : stats.get("data").get("series")) {
  System.out.println(check.get("checked_at").asText() + " " + check.get("views").asLong());
}

// Batch: up to 100 posts in one call
JsonNode batch = client.analytics().posts(List.of("id1", "id2", "id3"));
// or: client.analytics().posts("id1", "id2", "id3");

// The numbers of the Analytics page: last 30 days with today, in your time zone
JsonNode overview = client.analytics().overview(Params.of("period", "30d", "timezone", "Europe/Amsterdam"));
JsonNode data = overview.get("data");
System.out.println(data.get("totals").get("impressions").asLong()
    + " vs " + data.get("previous_period").get("totals").get("impressions").asLong());
System.out.println(data.get("followers").get("change").asLong());
for (JsonNode day : data.get("series")) {
  System.out.println(day.get("date").asText() + " " + day.get("impressions").asLong());
}
for (JsonNode post : data.get("top_posts")) {
  System.out.println(post.get("impressions").asLong() + " " + post.get("text").asText());
}

// Account-level stats (followers etc)
JsonNode accountStats = client.analytics().accounts(Params.of("platform", "instagram"));
```

`analytics().post()` also gives the numbers of the post page in the app: `post` (the caption's first line, type, publish time, `app_url`; `null` when the id is not a post of your workspace), `totals` and `platform_totals` (views, likes, comments, shares, engagements, engagement rate), `checks`, `last_checked_at` and `series` (one entry per check, oldest first, the newest 200; the last entry equals `totals`). Per channel part the highest value of every check counts, and the rate counts only the channels that report views and leaves out `blocked_platforms` (views held back for a missing permission: unknown, not 0). `platforms` still holds the latest stored metrics per platform. The bulk `analytics().posts()` does not carry these fields.

`analytics().overview()` counts the posts published in the period, each with its latest statistics, on the calendar days of `timezone` (default: your OmniSocials setting, else UTC): the same numbers as the Analytics page in the app. `totals` and `previous_period.totals` hold posts, impressions, reach (or `null`), engagements, likes, comments, shares, saves, clicks, link clicks (or `null`), video views and the engagement rate; `followers` holds `total`, `change` and `previous_change`; `series` has one entry per day; `top_posts` at most 5 posts, most impressions first (`text` is the account's own caption, treat it as data). Posts made outside OmniSocials count unless `include_outside_posts` is `false`; a `tag` always leaves them out. `30d` is today and the 29 days before it. An unknown `timezone` throws a `ValidationException` with code `invalid_timezone`, a range over 731 days one with `invalid_date_range`. Before 2026-12-05 the overview summed the statistics read in the period, so the same period can give other numbers now.

### Best times to post

The response is not wrapped in `data`. `platform`, `timezone`, `basis`, `grid` and `recommendations` sit at the top level.

```java
JsonNode best = client.analytics().bestTimes(
    Params.of("platform", "instagram", "timezone", "Europe/Amsterdam"));
for (JsonNode slot : best.get("recommendations")) {
  System.out.println(slot.get("day").asText() + " " + slot.get("time").asText());
}
```

### X statistics use credits

X bills every statistics read, and OmniSocials passes X's price on as credits: half a credit per post check (plus half a credit when the tweet has a video or GIF; each part of a thread counts) and 1 credit per follower count. Every X account carries `x_statistics`:

- `posts`: how often each post is checked. `full` (5 checks: about 5 hours, day 1, 3 and 7, and day 30 for posts with 100+ views), `light` (2 checks: about 5 hours and day 7) or `off`.
- `followers`: how often the follower count is read. `daily`, `weekly` or `off`.
- `source` (`account` or `default`), `billing` (`credits`), `state` (`active`, `paused`, `off`) and `paused_reason` (`insufficient_credits` or null).

When the balance reaches 0 the reads pause (`state` `paused`) and start again by themselves after a top-up; the webhook events `x_statistics.paused` and `x_statistics.resumed` say so. `x_statistics.charging` in the answer of `client.credits().get()` says whether reads are charged yet and from when.

```java
// How often an X account is checked (opt-in scope accounts:write, billing rights)
JsonNode account = client.accounts().updateXStatistics(
    "1234_x", Params.of("posts", "light", "followers", "daily")); // one key or both
System.out.println(account.get("data").get("x_statistics").get("state").asText());

// "Update now": read one post's X numbers now (scope analytics:read)
JsonNode fresh = client.analytics().refreshPost(9123);
System.out.println(fresh.get("data").get("credits_used").asDouble());

// The balance and what X statistics cost (opt-in scope credits:read, billing rights)
JsonNode credits = client.credits().get().get("data");
System.out.println(credits.get("balance").asInt() + " "
    + credits.get("x_statistics").get("total_credits_month").asDouble());
```

`analytics().refreshPost` costs nothing when the post was already read that day (UTC) and works at most 5 times a post and 100 times an organisation a day. Errors: `402 insufficient_credits`, `409 refresh_not_available` (no published X tweet), `429 refresh_limit`, `502 refresh_failed` (nothing charged). Because it can cost credits, the SDK retries it only after a 429, never after a 5xx or a timeout. `accounts().updateXStatistics` needs the opt-in scope `accounts:write` and billing rights (manage_billing) for the key's creator, sends only the keys you give, and answers `400 validation_error`, `invalid_value` or `not_supported` (not an X account) and `403 insufficient_permission` (no billing rights for the key's creator). `credits().get` needs the opt-in scope `credits:read` and billing rights. `accounts().update(id, Map)` sends a body you build yourself (`{ "x_statistics": ... }`).

## Locations (Instagram and Threads place tagging)

```java
JsonNode results = client.locations().search("Griffith Observatory");
String placeId = results.get("data").get(0).get("id").asText();

JsonNode check = client.locations().validate(placeId);
if (check.get("valid").asBoolean()) {
  client.posts().create(Params.builder()
      .put("content", "Golden hour at the observatory")
      .put("channels", List.of("instagram"))
      .put("media_urls", List.of("https://example.com/observatory.jpg"))
      .put("location_id", placeId)
      .put("scheduled_at", "2026-08-01T18:30:00Z")
      .build());
}
```

Threads uses its own location ids (a Facebook Place ID is not a Threads location id). Pass `platform` = `threads` and search by keyword, or by `latitude` plus `longitude` instead of a keyword; use a result's `id` as `threads.location_id` on a post:

```java
JsonNode results = client.locations().search(
    Params.of("platform", "threads", "q", "Griffith Observatory"));
// or around a point instead of a keyword:
JsonNode nearby = client.locations().search(
    Params.of("platform", "threads", "latitude", 34.1184, "longitude", -118.3004));
String threadsLocationId = results.get("locations").get(0).get("id").asText();

client.posts().create(Params.builder()
    .put("content", "Golden hour at the observatory")
    .put("channels", List.of("threads"))
    .put("threads", Params.of("location_id", threadsLocationId))
    .build());
```

The Threads response is `{ locations: [...] }` (each with nullable `name`, `address`, `city`, `country`, `latitude`, `longitude`) or `{ error: { code, message } }` with `code` one of `not_available`, `threads_not_connected`, `threads_reauth_required` (reconnect Threads), or `platform_error`. Threads location tagging is currently rolling out; until Meta approves the permissions it is disabled on production and calls return a clear error.

## Pinterest product tags

Tag products on a Pin so people can shop the items in the image. `client.pinterest().listProducts()` returns the product Pins of the connected Pinterest account; pass their `pin_id` values (max 24) as `product_tags` in the `pinterest` map of the post. Only product Pins of your own account can be tagged; products of other merchants cannot. The tags are added right after the Pin is published. A product that Pinterest refuses never fails the post: the outcome is on the post as `pinterest.product_tags_result` (`requested`, `tagged`, `skipped`, `error`).

```java
JsonNode result = client.pinterest().listProducts();

if (result.has("error")) {
  // HTTP 200 without `products`: pinterest_not_connected,
  // pinterest_catalog_access_required or platform_error
  System.err.println(result.get("error").get("code").asText());
} else {
  List<String> productTags = new ArrayList<>();
  for (JsonNode product : result.get("products")) {
    if (productTags.size() < 3) {
      productTags.add(product.get("pin_id").asText());
    }
  }

  client.posts().create(Params.builder()
      .put("content", "Our summer picks")
      .put("channels", List.of("pinterest"))
      .put("media_urls", List.of("https://example.com/summer-look.jpg"))
      .put("scheduled_at", "2026-08-01T09:00:00Z")
      .put("pinterest", Params.builder()
          .put("board_id", "1234567890")
          .put("title", "Summer picks")
          .put("product_tags", productTags)
          .build())
      .build());
}
```

Without `source` the list reads the Pinterest catalog (with `price`, `currency`, `availability` and `item_id`) when the connection has catalog access, else the account's own Pins. Catalog access is given one time in the OmniSocials composer: Pinterest options, Add products, Connect catalog. `listProducts(Params.of("source", "pins"))` scans up to 250 Pins per call, so `products` can be empty while `bookmark` is set; call again with `Params.of("source", "pins", "bookmark", bookmark)`. To check one Pin id or Pin link before you post, call `client.pinterest().validateProduct("813744226420795884")`. On `posts().update()` the `pinterest` map replaces the stored one, so leave `product_tags` out to remove the tags.

## Inbox

Read and reply to the social inbox (DMs, comments, and mentions) across connected platforms. Uses the `inbox:read` / `inbox:write` scopes.

```java
JsonNode conversations = client.inbox().listConversations(
    Params.of("platform", "instagram", "unread", true, "limit", 20));
for (JsonNode conversation : conversations.get("data")) {
  System.out.println(conversation.get("conversation_id").asText()
      + " unread=" + conversation.get("unread_count").asInt());
}

String conversationId = conversations.get("data").get(0).get("conversation_id").asText();
client.inbox().getMessages(conversationId, Params.of("limit", 50));
client.inbox().markRead(conversationId);
client.inbox().reply(conversationId, Params.of("text", "Thanks for reaching out!"));

// Hide or unhide a comment someone left on one of your posts (Facebook,
// Instagram, TikTok, YouTube, Threads). Delete removes it outright (Facebook,
// Instagram, TikTok; YouTube: hide instead), replies under it included.
String messageId = conversations.get("data").get(0).get("last_message").get("id").asText();
client.inbox().hide(messageId);        // hide
client.inbox().hide(messageId, false); // unhide
// Delete a comment, or one of your own replies (Facebook, Instagram, TikTok).
client.inbox().deleteMessage(messageId);

// Like or unlike a comment as the Page or account (Facebook, LinkedIn Page,
// TikTok). The returned message carries its liked flag.
JsonNode liked = client.inbox().like(messageId); // like
client.inbox().like(messageId, false);           // unlike
System.out.println(liked.get("data").get("liked").asBoolean()); // true
```

Conversation and message lists use cursor pagination (`pagination.next_cursor` / `pagination.has_more`), not the offset pagination used elsewhere in this API. `platform` accepts `instagram`, `facebook`, `linkedin`, `tiktok`, `youtube`, `x`, or `threads`; a message's `direction` is `"incoming"` or `"outgoing"`. Threads conversations are comments (replies people leave on your Threads posts) and mentions; there are no Threads DMs. Comments can be hidden on Facebook, Instagram, TikTok, YouTube, and Threads (Threads: incoming top-level replies only), and a hidden message keeps its place in the conversation with its `hidden` flag set; `hidden` is `true`/`false` on comments and JSON `null` on DMs. `liked` is `true`/`false` on Facebook, LinkedIn Page, and TikTok comments (whether the connected account liked it; on Facebook and LinkedIn it reflects likes made through OmniSocials, TikTok also syncs likes made in the TikTok app) and JSON `null` where the platform has no like through OmniSocials (DMs, Instagram, YouTube, X, Threads). A comment/mention's `post` carries `url` (public link when the platform provides one) and `media_type` (the platform's own label) next to `id`, `caption`, and `thumbnail`. The Threads inbox needs a Threads connection with the reply permission (a 401 `reauth_required` means reconnect Threads; an account connected before 2026-09-14 needs this once). TikTok and YouTube replies are comments only; TikTok replies are capped at 150 characters.

### Work queue: what needs an answer

`next()` hands out the next conversation that still needs a reply (the customer's latest DM with no reply after it, or an unreplied comment/mention that is not hidden), with the whole thread and the post it belongs to, so a reply can be drafted from one call. DMs that can still be answered come first, then Instagram/Facebook DMs whose 24-hour window has closed (`reply_window.open` is `false`: answer those from the native app or mark them read), then comments and mentions, oldest first. Replies typed in the native apps count as answers. Only unread items are served by default, so `markRead` is the durable way to skip one; `exclude` skips conversation ids for the current session only. Always pass `message_id` (the served `message.id`) to `reply` on comment threads: every comment on a post shares one conversation, and without it the reply goes under the newest comment on the post. Pass `include_next` = `true` to `reply` to get the following item in the same response. `listConversations(Params.of("unanswered", true))` gives the same set as a plain list.

```java
JsonNode next = client.inbox().next(Params.of("platform", "instagram")).get("data");
while (next != null && !next.isNull()) {
  JsonNode message = next.get("message");
  System.out.println(message.get("sender").get("username").asText() + ": " + message.get("text").asText());

  if (!next.get("reply_window").get("open").asBoolean()) {
    // An Instagram/Facebook DM past Meta's 24-hour window: reply would throw
    // 422 outside_messaging_window. Answer it in the app, or skip it.
    client.inbox().markRead(message.get("conversation_id").asText());
    next = client.inbox().next(Params.of("platform", "instagram")).get("data");
    continue;
  }

  JsonNode reply = client.inbox().reply(
      message.get("conversation_id").asText(),
      Params.of(
          "text", "Thanks! DM sent.",
          "message_id", message.get("id").asText(), // the comment being answered, not the newest one
          "include_next", true));
  next = reply.get("next"); // JSON null when nothing else is waiting; "remaining" sits beside it
}
```

### Tag the commenter on Facebook

On a Facebook comment, pass `mention_author` = `true` to `reply` and OmniSocials puts the tag `@[<commenter id>]` before your text: the reply starts with the commenter's name as a clickable link, and Facebook notifies them. Do not write the name or `@[id]` yourself. The answer then carries `mention` with `mention.status`: `tagged` (clickable tag), `plain_name` (Facebook did not accept the tag; the reply was edited to start with "@Name" as plain text), `failed` (the reply can show the raw `@[id]` text: delete it with `deleteMessage(data.id)` and send it again without the option) or `unverified` (posted, but not checked). Only comments on the Facebook Page's own posts; any other conversation answers 400 `mention_not_supported` and nothing is sent.

```java
JsonNode result = client.inbox().reply(conversationId, Map.of(
    "text", "Thanks, we ship to Belgium too!",
    "message_id", messageId,
    "mention_author", true)); // Facebook comments only; do not write the name yourself
if (!"tagged".equals(result.get("mention").get("status").asText())) {
  System.out.println(result.get("mention").get("message").asText());
}
```

### X DM replies use credits

X only supports the DM conversation type (no comments or mentions). Each X DM reply costs 2 prepaid credits, debited from the company balance before the message is sent and automatically refunded if the send fails:

```java
import com.omnisocials.errors.ApiException;

try {
  client.inbox().reply(conversationId, Params.of("text", "Thanks for the DM!"));
} catch (ApiException e) {
  if (e.getStatus() == 402 && "insufficient_credits".equals(e.getCode())) {
    System.err.println("Not enough credits to send this reply; top up in the dashboard.");
  } else if (e.getStatus() == 402 && "x_inbox_suspended".equals(e.getCode())) {
    System.err.println("This workspace's X inbox is suspended at zero balance until a top-up.");
  } else {
    throw e;
  }
}
```

A workspace's X inbox is automatically suspended once its credit balance hits zero; DMs that arrive while suspended are not recovered, so top up in the dashboard (Settings -> Organisation -> Billing -> Credits) as soon as possible; the top-up turns the inbox back on by itself. Replies on Instagram, Facebook, LinkedIn, TikTok, and YouTube stay free.

## Ads

Boost a published post or create a new ad on Meta, Pinterest, TikTok, LinkedIn, X and Google. Boosts and new ads are drafts: your code writes the draft, and the person who pays sees the amount and starts the ad in OmniSocials from the draft's `review_url`. A key starts and raises spend itself only with the opt-in **Start ads** switch (scope `ads:spend`). Without it `ads().activate()`, `ads().activateMulti()`, `ads().resume()`, `ads().drafts().launch()`, a budget raise or any change of a campaign that reached the network through `ads().update()`, and the parity calls that switch something on or raise a budget answer `403 start_in_app` (a `PermissionDeniedException`), and the error message names the page where the person does it. Google (`api_draft_only` on `ads().capabilities()`) always stops at the draft, also with `ads:spend`. `ads().pause()` and `ads().delete()` stay open, except on the networks in `api_stop_in_app` (Google), where a campaign that reached the network also answers `403 start_in_app`. Only a paused campaign resumes (`409 not_paused`). A draft that a person sent to the workspace's client for approval in OmniSocials carries `client_approval` (the client's answer: `waiting`, `approved`, `changes` with their `note`, or `cancelled`); while it waits, the launch answers `409 waiting_for_client`. A client of the organisation reads no leads, lead forms, ad comments or other people's details in Ads (`403 client_personal_data`). The calls that start or raise spend repeat the amount (`confirm_budget_amount`) and are not retried after a 5xx or a timeout, only after a 429, because the first attempt may have started the ad.

The `ads:read` and `ads:write` scopes are opt-in: create the API key with **Ads** switched on (Settings, API). `ads:spend` is the **Start ads** switch under it, offered only to a person with `manage_ads`. A key without a scope it needs gets a `PermissionDeniedException` with code `insufficient_scope`. Ad accounts are connected and picked in the OmniSocials dashboard. Budgets are in major units (10 = 10 EUR) in the ad account's currency: a draft whose `budget.currency` differs from an attached ad account's currency gets `400 currency_mismatch`, and an ads error may name the field in `e.getBody().path("error").path("param")` (here `budget.currency`).

### Create an ad (a draft the person starts)

```java
JsonNode caps = client.ads().capabilities().get("data");
System.out.println(caps.get("create_networks") + " " + caps.get("network_states"));

JsonNode draft = client.ads().drafts().create(Params.builder()
    .put("name", "Autumn sale")
    .put("objective", "traffic")
    .put("platforms", List.of("meta", "linkedin"))
    .put("budget", Params.of("amount", 10, "currency", "EUR"))
    .put("schedule", Params.of("duration_days", 7))
    .put("targeting", Params.of("countries", List.of("NL", "BE"), "automatic_audience", true))
    .put("ads", List.of(Params.builder()
        .put("media", List.of(Params.of(
            "url", "https://example.com/sale.jpg", "type", "image", "width", 1080, "height", 1350)))
        .put("primary_text", "30% off everything this week")
        .put("headline", "Autumn sale")
        .put("cta", "shop_now")
        .put("link", "https://example.com/sale")
        .build()))
    .build()).get("data");

// A draft spends nothing. The person checks it and starts it in OmniSocials:
System.out.println("Check and start the ad here: " + draft.get("review_url").asText());
```

A draft needs no ad account; `client.ads().drafts().attachAccount(groupId, "meta", adAccountId)` sets one, and `campaigns[].readiness` says what still stops a network. With a key that has `ads:spend`, `client.ads().drafts().launch(draft.get("group_id").asText(), 10)` starts the draft after the person agreed to the amount; Google is skipped with code `start_in_app`. Without `ads:spend` the call answers `403 start_in_app`. To confirm a different daily amount per campaign it takes `Params.of("confirm_budget_amounts", Params.of("41", 10, "42", 20))` as `launch(groupId, params)`. `drafts().update(groupId, params)` replaces the whole draft (HTTP PUT). On Meta an ad can carry a second upright 9:16 file for Stories and Reels: `placement_media` with `stories_reels` (`url`, `type`).

### Ad creatives (made in your brand)

`client.ads().creatives()` makes ads for you: pick one of the ad types (Customer story, Comparison, One number, Offer, How-to and more), give a brief, and OmniSocials makes 3 versions in the workspace's brand (picture, short video or carousel, with the ad text). Each made file is also in the media Library, so a draft can use it.

```java
JsonNode types = client.ads().creatives().types().get("data");
// types.get("makes").get("testimonial") says what a make produces, types.get("briefs") holds a starting
// brief per type, types.get("blocked") is null for a type that can be made, types.get("pricing") the cost.

JsonNode made = client.ads().creatives().make(
    "testimonial",
    "Quote: \"We plan a month of posts in one afternoon.\" - Sanne, Studio Noord").get("data");
// HTTP 202: 3 versions in status "making"

JsonNode versions;
boolean making;
do {
  Thread.sleep(5000);
  versions = client.ads().creatives()
      .list(Params.of("batch_id", made.get("batch_id").asText()))
      .get("data").get("creatives");
  making = false;
  for (JsonNode v : versions) {
    making |= "making".equals(v.get("status").asText());
  }
} while (making);

for (JsonNode v : versions) {
  if ("ready".equals(v.get("status").asText())) {
    // Put media.url in an ad of ads().drafts().create().
    System.out.println(v.get("media").get("url").asText() + " " + v.path("ad_text").path("headline").asText());
  }
}
```

A make costs 1 credit per version (3 per make) from the organisation's balance (`402 insufficient_credits` when it is too low; at most 20 makes an hour per workspace, `429 too_many_makes`). A version that fails gives its credit back. `make()` is not retried after a 5xx or a timeout (only a 429): read the batch with `list(Params.of("batch_id", ...))` to see whether it started. `make(Params.of("ad_type", ..., "brief", ..., "example_id", ...))` picks the example to follow. Facts are never made up: a name, a quote, a number or a price only comes from your brief, the brand kit or your posts, and a missing one shows as a [placeholder]. `list()` pages with `limit` (up to 60) and `before` (the answer's `next_before`); `get(id)` reads one version and `delete(id)` takes it out of the list (its files stay in the Library). `types()`, `list()` and `get()` need `ads:read`; `make()` and `delete()` need `ads:write` and the `manage_ads` permission.

### Boost a post

```java
JsonNode meta = null;
for (JsonNode account : client.ads().listAccounts().get("data")) {
  if ("meta".equals(account.get("platform").asText()) && account.get("is_selected").asBoolean()) {
    meta = account;
  }
}
String currency = meta.path("account_info").path("currency").asText("EUR");

JsonNode boost = client.ads().boost(Params.builder()
    .put("post_id", 12345)
    .put("ad_account_id", meta.get("id").asLong())
    .put("budget", Params.of("type", "daily", "amount", 5, "currency", currency))
    .put("targeting", Params.of("countries", List.of("NL")))
    .build()).get("data");

// The boost is a draft: the person starts it in OmniSocials.
System.out.println(boost.get("status").asText()); // "draft"
```

`client.ads().boostMulti(params)` makes one draft boost per ad account (`ad_account_ids`, up to 10, the same budget each). `suggestions()` lists posts that do better than your median, `overview()` the totals (`totals.spend` is null when the campaigns use more than one currency: read `totals_by_currency`, one row per currency, or `totals_converted` for the spend of every currency in `display_currency` at the ECB rate of each day), and `list()`, `get(id)`, `pause(id)` and `delete(id)` manage campaigns. Keyword ideas through the connected Google Ads account: `researchKeywords(Params.of("keywords", List.of("running shoes"), "country", "NL"))` and `keywordMetrics(Params.of("keywords", List.of("running shoes", "trail shoes")))`.


### The rest of the Ads API

Each group hangs off `client.ads()`. A network without a feature answers `400 not_supported_on_network`; `capabilities().get("data").get("features")` lists what each network offers. Params are `Map<String, Object>` and results `JsonNode`, like the rest of the SDK.

| Accessor | What it covers |
|----------|----------------|
| `objects()` | the live tree of an ad account (`tree`), one campaign, ad set or ad (`get`, `update`, `setStatus`, `duplicate`), the import of campaigns made outside OmniSocials (`importStatus`, `startImport`, `listExternal`, `getExternal`) |
| `targeting()` | `search`, `browse`, `reachEstimate`, `bidSuggestions` |
| `audiences()` | customer lists, lookalikes and company lists: `list`, `create`, `get`, `update`, `delete`, `addMembers`, `removeMembers`, `addCompanies` (raw emails and phones are hashed before they leave) |
| `campaignAds()` | the ads of a campaign: `list`, `add` (created paused), `get`, `setStatus`, `review` |
| `leadForms()`, `leads()` | lead forms (`list`, `create`, `get`, `update`, `delete`, `sendTestLead`) and their leads (`list`, `counts`, `update`) |
| `conversions()` | `destinations`, `goals`, `createCustom`, `sendEvents` |
| `insights()`, `reports()` | `query`, `campaign`, `ad`, `timeline`, `performance`, `alerts`; background reports (`list`, `start`, `get`) |
| `rules()` | automated rules: `list`, `create`, `templates`, `preview`, `activity`, `undo`, `get`, `update`, `delete`, `previewSaved`, `runs` |
| `results()` | your own numbers per campaign and day: `list`, `upload`, `totals`, `metrics`, `putMetric` |
| `media()`, `previews()`, `partnership()`, `comments()` | the network's media library, previews drawn by the network (`create`, `forAd`), Meta partnership ads (`listContent`, `listPermissions`, `setPermission`), comments on ads |
| `accounts()` | one ad account: `health`, `finance`, `updateSettings`, `listUsers`, `addUser`, `removeUser`, `activity`, `businesses`, `dsa`, `hierarchy`, `identities` |
| `reachFrequency()`, `studies()`, `budgetSchedules()` | Meta reach and frequency, A/B tests, planned budget increases |
| `google()` | Google reports: `searchTerms`, `recommendations`, `keywords`, `assets`, `sharedBudgets`, `bidStrategies`, `adSchedule`, `labels`, `localServicesLeads` |

On campaigns: `client.ads().duplicate(id, params)` (a new draft) and `client.ads().bulkStatus(ids, "paused", null)`.

```java
// Search an interest, then target it on Meta in a draft.
JsonNode item = client.ads().targeting()
    .search(Params.of("ad_account_id", 51, "type", "interest", "q", "yoga"))
    .get("data").get("items").get(0);
Map<String, Object> targeting = Params.of(
    "countries", List.of("NL"),
    "networks", Params.of("meta", Params.of("include",
        Params.of("interest", List.of(Params.of("id", item.get("id").asText(), "name", item.get("name").asText())))))));

// Pause one ad set made outside OmniSocials (no amount needed to pause).
client.ads().objects().setStatus(51, "ad_set", "23851", "paused", null);
```

The same money rule holds here: switching anything on (`objects().setStatus`, `campaignAds().setStatus`, `bulkStatus` with `active`), adding ads to a running campaign (`campaignAds().add`), a change of an object on the network (`objects().update`, `objects().duplicate`), a rule that can raise spend (`rules().create` and `rules().update` with `confirm_max_daily_budget`, `rules().undo`), a spend cap change (`accounts().updateSettings`), a reach and frequency reservation (`reachFrequency().reserve`), a study (`studies().create`) and a planned budget increase (`budgetSchedules().create`) need a key with `ads:spend` (else, and on Google always, `403 start_in_app`; a rule: `403 rule_raises_spend`). Each needs the amount from the person's explicit yes, and none of them is retried after a 5xx or a timeout. Rules that notify, pause or lower a budget work with `ads:write`, and at run time a rule never acts on Google. Pausing, deleting and archiving stay open, except on Google.

## Webhooks

Events: `post.scheduled`, `post.published`, `post.failed`, `post.approved` (the last step of a post's approval workflow is approved) and `post.rejected` (an approver rejects the post; it will not publish). The two approval events carry `data.approval` with `status`, `decided_by` (the approver's user id) and `reason` (null on `post.approved`), and an empty `data.targets`. `ad.status_changed` fires when an ad campaign changes status (for example `pending_review` to `active` or `rejected`); its `data` is the campaign, not a post: `campaign_id`, `workspace_id`, `name`, `platform`, `campaign_type`, `status`, `previous_status`, `external_campaign_id` and `budget`. More ad events: `ad.created`, `ad.updated`, `ad.review`, `ad.delivery_issue`, `campaign.created`, `campaign.updated`, `campaign.budget` (these carry the campaign plus `details`), `lead.received`, `ads.sync_failed`, `ads.sync_recovered`, `ads.initial_sync_completed` and `ad_rule.triggered`. Subscribing to `ad.status_changed` or any other Ads event (`ad.*`, `campaign.*`, `lead.*`, `ads.*`, `ad_rule.*`) needs the `ads:read` scope on the key and `access_ads` for its person (`403 insufficient_scope` / `insufficient_permission`). `x_statistics.paused` and `x_statistics.resumed` fire when the organisation's X statistics stop at 0 credits or start again after a top-up, one delivery per workspace with X; `data` is `{ workspace_id, account_id, reason }` (`reason` is `insufficient_credits` or `credits_added`).

### Manage endpoints

```java
JsonNode created = client.webhooks().create(Params.builder()
    .put("url", "https://example.com/omnisocials/webhook")
    .put("events", List.of("post.published", "post.failed"))
    .build());
String webhookId = created.get("data").get("id").asText();
System.out.println(created.get("data").get("secret").asText()); // save it, only shown once

client.webhooks().list();
client.webhooks().get(webhookId);
client.webhooks().update(webhookId, Params.of("is_active", false));
JsonNode rotated = client.webhooks().rotateSecret(webhookId); // the old secret keeps signing for 24 hours
client.webhooks().delete(webhookId);
```

Every webhook carries `workspace_id`. `list` and `get` also return the organisation-wide webhooks of the key's organisation (`workspace_id` null, made in the OmniSocials dashboard; they receive the events of every workspace), and `update`, `delete` and `rotateSecret` work on them too. Webhooks you create through the API belong to the key's workspace. When the person behind a webhook loses access to the organisation or workspace, OmniSocials switches the webhook off: `is_active` is false and `last_failure.error` says why. `update(id, Params.of("is_active", true))` switches it on again.

### Verify deliveries (Spring Boot example)

Every delivery is signed with your webhook secret. The `X-OmniSocials-Signature` header has the form `t=<unix>,v1=<hex>` where the hex value is an HMAC-SHA256 of `"{timestamp}.{rawBody}"`. Always verify against the RAW request body:

```java
import com.fasterxml.jackson.databind.JsonNode;
import com.omnisocials.Webhooks;
import com.omnisocials.errors.WebhookVerificationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OmniSocialsWebhookController {

  private final String secret = System.getenv("OMNISOCIALS_WEBHOOK_SECRET");

  @PostMapping("/omnisocials/webhook")
  public ResponseEntity<Void> handle(
      @RequestBody String rawBody, // Spring gives you the raw body as a String
      @RequestHeader("X-OmniSocials-Signature") String signature) {
    JsonNode event;
    try {
      event = Webhooks.verifySignature(rawBody, signature, secret, 300);
    } catch (WebhookVerificationException e) {
      return ResponseEntity.badRequest().build();
    }

    switch (event.get("type").asText()) {
      case "post.published":
        System.out.println("Published: " + event.get("data").get("post_id").asText());
        break;
      case "post.failed":
        System.err.println("Failed: " + event.get("data").get("post_id").asText());
        break;
      case "post.rejected":
        System.err.println("Rejected: " + event.get("data").get("post_id").asText()
            + " " + event.get("data").get("approval").get("reason").asText());
        break;
      default:
        break;
    }
    return ResponseEntity.ok().build();
  }
}
```

`Webhooks.verifySignature` uses a constant-time comparison (`MessageDigest.isEqual`), rejects timestamps older than the tolerance in seconds (replay protection, default 300), throws `WebhookVerificationException` on any failure, and returns the parsed event on success.

### Rotate the secret without missing deliveries

For 24 hours after `rotateSecret`, every delivery carries two headers: `X-OmniSocials-Signature`, signed with the new secret, and `X-OmniSocials-Signature-Previous`, signed with the old secret (same format, same timestamp and body). Verify the first with the new secret and, when that fails, the second with the old one:

```java
JsonNode verifyDelivery(String rawBody, String signature, String previousSignature) {
  try {
    return Webhooks.verifySignature(rawBody, signature, System.getenv("OMNISOCIALS_WEBHOOK_SECRET")); // the new secret
  } catch (WebhookVerificationException e) {
    if (previousSignature == null || previousSignature.isEmpty()) {
      throw e;
    }
    // previousSignature = the X-OmniSocials-Signature-Previous header
    return Webhooks.verifySignature(rawBody, previousSignature, System.getenv("OMNISOCIALS_WEBHOOK_SECRET_OLD")); // the old secret
  }
}
```

Rotating again within the 24 hours replaces the previous secret with the one you just rotated out.

## Limits and feature requests

`client.limits().list()` lists what OmniSocials cannot do, why (`says`) and what to do instead (`instead`): platform rules, features not built yet, features that work in the OmniSocials app only. Read it before you tell a person that something is not possible. When the person still wants a `requestable` entry, send a feature request with its `limit_id`. The request is stored for the person who owns the key; they see it in OmniSocials (Settings, Request a feature) and get an email when its status changes. Works with every key, no scope needed.

```java
import com.omnisocials.errors.ApiException;

JsonNode limits = client.limits().list(Params.of("platform", "telegram")); // "area": "posts", "inbox", ...
for (JsonNode limit : limits.get("data")) {
  System.out.println(limit.get("id").asText() + ": " + limit.get("says").asText()
      + " requestable=" + limit.get("requestable").asBoolean());
}

try {
  JsonNode result = client.featureRequests().create(Params.builder()
      .put("summary", "Post our daily update to the Announcements topic of our Telegram group, not to the whole group.")
      .put("platform", "telegram")
      .put("limit_id", "telegram.forum_topics")
      .build());
  // "created" (new), "voted" (added a vote to your organisation's open request)
  // or "already_requested" (you asked before; data is that request)
  System.out.println(result.get("outcome").asText() + " " + result.get("data").get("id").asLong());
} catch (ApiException e) {
  if (!"not_requestable".equals(e.getCode())) {
    throw e;
  }
  // A platform rule or a choice of OmniSocials: nothing was stored.
  JsonNode limit = e.getBody().get("error").get("limit");
  System.out.println(limit.get("says").asText() + " " + limit.get("instead").asText(""));
}

JsonNode mine = client.featureRequests().list(); // newest first, at most 50
JsonNode one = client.featureRequests().get(mine.get("data").get(0).get("id").asLong()); // status, team_answer, team_replies
```

A limit is `{ id, kind, kind_label, area, platforms, title, says, instead, requestable }`; `kind` is `platform`, `by_design`, `not_built`, `beta`, `dashboard_only` or `needs_setup`, and `requestable` is false for `platform` and `by_design`. `limits().list()` also returns `kinds` (a label per kind). A request carries `status` (`open`, `in_progress`, `completed`, `declined`), `votes_count`, `team_answer` and `team_replies`. `summary` is 10 to 1000 characters (what the person wants to do and why), `title` at most 120 (made from the summary when left out); `area` is one of posts, media, inbox, analytics, automations, accounts, ads, team, other. Errors: `400 invalid_summary` / `invalid_title` / `invalid_platform` / `invalid_area` / `unknown_limit`, `409 not_requestable` (the entry is in `error.limit` of `getBody()`), `429 too_many_requests` (10 an hour per person), and `400 invalid_id` / `404 not_found` on `get`.

## Health

```java
JsonNode health = client.health(); // { "status": "ok", "version": "1.0.0", "timestamp": "..." }
```

## Error handling

All exceptions thrown by the SDK extend `OmniSocialsException` (unchecked). Non-2xx API responses throw an `ApiException` subclass with `getStatus()`, `getCode()`, `getMessage()`, and the parsed `getBody()`:

| Class | Status | Typical API codes |
|---|---|---|
| `ValidationException` | 400 / 422 | `validation_error`, `platform_not_connected`, `invalid_file_type` |
| `AuthenticationException` | 401 | `unauthorized`, `invalid_api_key` |
| `PermissionDeniedException` | 403 | `forbidden`, `insufficient_scope` |
| `NotFoundException` | 404 | `not_found` |
| `RateLimitException` | 429 | `rate_limit_exceeded` (exposes `getRetryAfter()` seconds) |
| `ServerException` | >= 500 | `internal_error` |
| `ApiConnectionException` | n/a | network failure or timeout |
| `WebhookVerificationException` | n/a | invalid webhook signature |

```java
import com.omnisocials.errors.*;

try {
  client.posts().create(Params.of("content", "Hi", "channels", List.of("instagram")));
} catch (RateLimitException e) {
  System.out.println("Rate limited, retry in " + e.getRetryAfter() + "s");
} catch (ValidationException e) {
  System.err.println("Bad request (" + e.getCode() + "): " + e.getMessage());
  System.err.println(e.getBody());
} catch (ApiConnectionException e) {
  System.err.println("Network problem: " + e.getMessage());
} catch (ApiException e) {
  System.err.println("API error " + e.getStatus() + " (" + e.getCode() + "): " + e.getMessage());
}
```

## API scopes

Each API key carries scopes: `posts:read`, `posts:write`, `media:write`, `accounts:read`, `analytics:read`, `webhooks:manage`, plus the opt-in `automations:read` / `automations:write` for comment-to-DM automations, `ads:read` / `ads:write` for ads, `ads:spend` (the **Start ads** switch) to start ads and raise their spend, `accounts:write` for `accounts().update` and `credits:read` for `credits().get`. A call with a missing scope throws `PermissionDeniedException` with code `insufficient_scope`.

## Documentation

Full API reference and guides: [https://docs.omnisocials.com](https://docs.omnisocials.com)

## License

MIT
