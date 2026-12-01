package com.omnisocials.resources;

import com.fasterxml.jackson.databind.JsonNode;
import com.omnisocials.OmniSocials;
import java.util.Map;

/**
 * Comment-to-DM automations. Accessed via {@code client.automations()}.
 *
 * <p>An automation answers a keyword in an Instagram comment (or a DM, or a
 * story reply) with a DM, once per person, with an optional public reply under
 * the comment. With {@code platform} {@code facebook} it runs on a Facebook
 * Page instead, and the DM lands in Messenger (a Page has no story replies).
 * With {@code platform} {@code x} it answers a keyword in a DM to the X
 * account ({@code dm} kind only, no post, no public reply) while X DMs are on
 * for the workspace; every X answer ends with "Reply STOP to stop automatic
 * messages." and a person who replies STOP gets no automatic DM again.
 * The scopes are opt-in on the API key: {@code automations:read}
 * for list / get / listEvents / results / eventStory, {@code automations:write} for create / update /
 * delete (and for {@code comment_dm_automation} on
 * {@link PostsResource#create(Map)}).
 */
public final class AutomationsResource extends ApiResource {

  public AutomationsResource(OmniSocials client) {
    super(client);
  }

  /**
   * {@code GET /automations} - list the workspace's comment-to-DM automations.
   * Requires the {@code automations:read} scope (opt-in on the API key).
   */
  public JsonNode list() {
    return client.get("/automations");
  }

  /**
   * {@code GET /automations?status=&platform=&post_id=} - list with filters.
   * Query params: {@code status} ({@code active} | {@code paused} |
   * {@code completed}), {@code platform} ({@code instagram} |
   * {@code facebook} | {@code x}), {@code post_id} (only the automations bound to that
   * OmniSocials post). Requires the {@code automations:read} scope.
   */
  public JsonNode list(Map<String, Object> query) {
    return client.get("/automations", query);
  }

  /**
   * {@code GET /automations/:id} - fetch a single automation. Requires the
   * {@code automations:read} scope (opt-in on the API key).
   */
  public JsonNode get(String id) {
    return client.get("/automations/" + seg(id));
  }

  /**
   * {@code POST /automations} - create a comment-to-DM automation.
   * {@code platform} is {@code instagram} (default) or {@code facebook}: on a
   * Facebook Page a keyword in a comment (or a Messenger message to the Page)
   * is answered in Messenger, and a Page has no story replies.
   * {@code platform} {@code x} answers a keyword in a DM to the X account:
   * {@code trigger.kinds} must be {@code ["dm"]} (X allows an automated DM
   * only after the person wrote first), with no post and no public reply; an
   * active X automation needs X DMs on for the workspace
   * ({@code 409 x_dms_off}; {@code status} {@code paused} always saves), and
   * every X answer ends with "Reply STOP to stop automatic messages.". Bind
   * it to one post with {@code post_id} (an OmniSocials post that goes to the channel,
   * scheduled or live; one automation per post and platform),
   * {@code instagram_media_id} (an Instagram post published outside
   * OmniSocials) or {@code facebook_post_id} (a Page post published outside
   * OmniSocials, as {@code {page-id}_{post-id}} or the post id alone; implies
   * {@code facebook}), at most one; a {@code trigger} with {@code scope}
   * {@code next_post} or {@code any} needs none.
   *
   * <p>{@code actions} is required: {@code Map.of("dm", Map.of("text", "..."))}
   * (max 1000 characters, 640 with a {@code button}) plus an optional {@code public_reply}
   * ({@code enabled}, {@code variations}; comment kind only, up to 10 of 300
   * characters). {@code trigger} is a map of {@code kinds} (one or more of
   * {@code comment}, {@code dm}, {@code story_reply}; default
   * {@code ["comment"]}), {@code scope} ({@code post} default,
   * {@code next_post}, {@code any}), {@code keywords} (up to 20 of 60
   * characters, required unless {@code match} is {@code any}) and
   * {@code match} ({@code word} default, {@code contains}, {@code any}).
   * {@code word} is the keyword as a whole word, in the forms people write
   * it (capitals, accents, fancy letters, longer letter runs like
   * "guideee", a plural or common ending like "guides"), never part of
   * another word ("linkedin" does not match "link"), no typos;
   * {@code contains} finds it anywhere in the text; {@code any} answers
   * every comment or message.
   * {@code limits} is a map of {@code max_sends} and {@code stop_at} (both
   * optional). {@code status} is {@code active} (default) or {@code paused}.
   * Meta rules, the same on Instagram and Facebook: one private reply per
   * comment, within 7 days; OmniSocials caps sends at 700 DMs an hour per
   * account and platform, and on X at 15 per 15 minutes and 450 a day; an
   * answer over a cap waits in a queue ({@code queued}) for up to about a
   * day on Instagram and Facebook (an hour on X).
   *
   * <p>Follow first (Instagram only): {@code follow_gate} in {@code actions}
   * (a map of {@code enabled}, {@code first_message} and
   * {@code not_following}, each message a map of {@code text} and
   * {@code button}) sends the link (the {@code dm} text) only to people who
   * follow the account. A comment gets the first message as the private
   * reply, with one button; a tap makes OmniSocials ask Instagram whether
   * the person follows. A follower gets the link, anyone else gets the
   * {@code not_following} message with its button, and every later tap
   * checks again. A DM or a story reply is checked at once. When Instagram
   * gives no answer the link goes out anyway. Texts hold 640 characters,
   * buttons 20; a text or button left out is the default. {@code null} or
   * {@code false} turns it off. The response carries the gate with its texts
   * ({@code null} on Facebook and X) and {@code stats.followed}.
   *
   * <p>Follow-up (Instagram and Facebook): {@code follow_up} in
   * {@code actions} (a map of {@code enabled}, {@code text},
   * {@code delay_hours}, {@code button}, a map of {@code title} and
   * {@code url}, and {@code tap}, a map of {@code text} and {@code button})
   * sends one more DM {@code delay_hours} (1 to 23, default 23) after the
   * answer (the {@code dm} text) went out. {@code text} is required when it
   * is on (max 1000 characters, 640 with a {@code button}); {@code button}
   * is an optional link button ({@code title} 1 to 20 characters,
   * {@code url} an {@code https://} or {@code http://} address of up to
   * 2000). Meta allows an automatic message only within 24 hours after the
   * person's last DM, button tap or quick reply; the comment and the
   * private reply do not open that window. So on an Instagram comment with
   * Follow first off the first DM becomes a tap step, a short text with one
   * button ({@code tap}, Instagram only, {@code text} max 640 and
   * {@code button} max 20 characters; default "Tap the button and I'll send
   * you the link 👇" / "Send me the link"): the tap sends the link, and
   * until then the event is {@code waiting} with {@code follow_gate.mode}
   * {@code tap}. People who never tap get no link and no follow-up. With
   * Follow first on, its own tap is the tap; DM and story reply triggers
   * need none. A Facebook comment answer has no button: only people who
   * answer the DM in Messenger get the follow-up. {@code null},
   * {@code false} or {@code enabled: false} turns it off and keeps the
   * texts. The response carries {@code actions.follow_up} ({@code enabled},
   * {@code text}, {@code delay_hours}, {@code button} or {@code null},
   * {@code tap} filled in on Instagram and {@code null} on Facebook; the
   * whole follow-up is {@code null} on X) and {@code stats.follow_ups_sent}
   * / {@code stats.follow_ups_skipped}. A tap on the follow-up's button is
   * counted the same way as the DM's link button when its {@code url}
   * starts with {@code https://} (an {@code http://} button goes out as it
   * is, not counted; {@code stats.follow_up_clicks}).
   *
   * <p>Link button (Instagram and Facebook): {@code button} in the
   * {@code dm} map ({@code Map.of("text", "...", "button", Map.of("title",
   * "Get the guide", "url", "https://..."))}) puts a link button under the
   * DM. {@code title} holds 1 to 20 characters and {@code url} is an
   * {@code https://} address of up to 900 (an {@code http://} address is a
   * {@code 400 validation_error}; the response carries the parsed address,
   * so a space becomes {@code %20}); with a button the DM text holds 640 characters (else 1000). Instagram shows it
   * as a button on every answer; Facebook on a DM answer in Messenger,
   * while a Facebook comment answer (the private reply) carries the address
   * on its own line under the text instead, and that one is not counted.
   * The button opens a short link on OmniSocials that counts the tap and
   * forwards to {@code url}; it works for 60 days after the DM and while the
   * organisation has a plan, and a link checker never counts. A link
   * written in the DM text itself is never rewritten or counted. X has no buttons in DMs: a button on an X
   * automation is a {@code 400 dm_button_not_supported} ({@code null} is
   * fine). The response carries {@code actions.dm.button} ({@code title},
   * {@code url}, or {@code null}; always {@code null} on X) and the stats
   * {@code linked} (answers sent with a counted button), {@code clicked}
   * (those buttons tapped, the first tap per answer),
   * {@code follow_up_clicks} and {@code answered} (people who wrote back
   * within 7 days of the answer).
   *
   * <p>Requires the {@code automations:write} scope (opt-in on the API key).
   * Errors: {@code 400 validation_error},
   * {@code 400 follow_gate_instagram_only},
   * {@code 400 follow_up_not_supported} (a follow-up switched on on X),
   * {@code 400 dm_button_not_supported} (a DM link button on X),
   * {@code 400 post_not_instagram},
   * {@code 400 post_not_facebook}, {@code 400 post_required},
   * {@code 404 post_not_found}, {@code 404 instagram_media_not_found},
   * {@code 404 facebook_post_not_found}, {@code 409 instagram_not_connected},
   * {@code 409 instagram_needs_reauth}, {@code 409 facebook_not_connected},
   * {@code 409 facebook_needs_reauth}, {@code 409 x_not_connected},
   * {@code 409 x_dms_off}, {@code 409 automation_exists} (the error body
   * also carries {@code automation_id}).
   */
  public JsonNode create(Map<String, Object> params) {
    return client.post("/automations", params);
  }

  /**
   * {@code PATCH /automations/:id} - partial update. Each section
   * ({@code trigger}, {@code actions}, {@code limits}) is merged into the
   * stored one; keys you omit keep their value: new {@code trigger.keywords}
   * keep the kinds, the scope and the match; a new {@code actions.dm.text}
   * keeps the public reply; {@code limits.stop_at} keeps {@code max_sends}.
   * {@code public_reply.enabled: false} or {@code variations: []} turns the
   * public reply off; {@code follow_gate.enabled: false} turns Follow first
   * off and keeps its texts, new texts keep the switch, and
   * {@code follow_gate: null} turns it off; {@code follow_up} merges the
   * same way ({@code tap} key by key, {@code button: null} removes the
   * button, {@code null}, {@code false} or {@code enabled: false} turns it
   * off and keeps the texts); a {@code dm} without {@code button} keeps
   * the stored link button, a new one replaces it (send {@code title} and
   * {@code url} together) and {@code dm.button: null} (through
   * {@code Params.builder().put("button", null)}) removes it and keeps the
   * text; {@code limits.max_sends: null}
   * removes that limit.
   * {@code status: "paused"} pauses and {@code "active"} resumes; another
   * {@code post_id} / {@code instagram_media_id} / {@code facebook_post_id}
   * moves the automation to that post. The platform cannot change: a
   * {@code platform} other than the automation's is a
   * {@code 400 platform_immutable}. {@code status: "active"} on an X
   * automation needs X DMs on for the workspace ({@code 409 x_dms_off}). A
   * {@code completed} automation starts again when its limits or trigger
   * change. Requires the
   * {@code automations:write} scope. {@code 400 no_fields} when the body is
   * empty; {@code 400 follow_up_not_supported} for a follow-up switched on
   * on an X automation; {@code 400 dm_button_not_supported} for a DM link
   * button on an X automation.
   */
  public JsonNode update(String id, Map<String, Object> params) {
    return client.patch("/automations/" + seg(id), params);
  }

  /**
   * {@code DELETE /automations/:id} - delete an automation. Returns
   * {@code null} (204). Requires the {@code automations:write} scope.
   */
  public JsonNode delete(String id) {
    return client.delete("/automations/" + seg(id));
  }

  /**
   * {@code GET /automations/:id/events} - the automation's activity: one
   * event per person it answered, skipped or failed on. Requires the
   * {@code automations:read} scope.
   *
   * <p>The response is not the plain list envelope: {@code { data: [...],
   * counts: { sent: 12, skipped: 3 }, pagination: {...} }}, where
   * {@code counts} is the number of events per outcome (an outcome with no
   * events is left out), plus {@code clicked} and {@code answered} over all
   * events of the automation (they overlap the outcome counts, so do not add
   * them up). Each event carries {@code kind} ({@code comment},
   * {@code dm}, {@code story_reply}), {@code outcome} (also {@code queued}:
   * waits for a free slot under the send cap, out as soon as there is room;
   * {@code opted_out}: the person replied STOP on X; and {@code waiting}:
   * Follow first, asked to follow, the link goes out after the follow, or
   * the tap step of a follow-up, the link goes out after the tap),
   * {@code reason} / {@code reason_label} (X adds the skip reasons
   * {@code dms_closed}, {@code no_credits}, {@code opted_out} and
   * {@code automation_off}; Follow first adds {@code already_waiting};
   * {@code plan_inactive} = the organisation had no active plan or trial,
   * so nothing was sent), {@code person} ({@code id}, {@code username}; on
   * Facebook the person's name, since Facebook has no @handle),
   * {@code trigger_id}, {@code trigger_text}, {@code message} (the DM sent),
   * {@code public_reply}, {@code platform_message_id}, {@code follow_gate}
   * (Follow first: {@code state} {@code waiting} or {@code done},
   * {@code asked_at}, {@code taps}, {@code followed}, {@code checked},
   * {@code after_ask}, {@code mode}; else {@code null}; {@code mode} is
   * {@code follow}, or {@code tap} for the tap step of a follow-up, which
   * checks no follow: {@code checked} stays {@code false} and
   * {@code followed} is {@code null} after the tap), {@code follow_up} (the
   * follow-up of this answer: {@code state} {@code scheduled},
   * {@code sending}, {@code sent}, {@code skipped} or {@code failed},
   * {@code due_at}, {@code sent_at}, {@code reason},
   * {@code reason_label}, {@code platform_message_id}; else {@code null}.
   * {@code reason} only on {@code skipped} and {@code failed}:
   * {@code automation_off}, {@code follow_up_off}, {@code plan_inactive},
   * {@code opted_out}, {@code team_answered}, {@code window_closed} (the
   * person's last tap or message is older than 24 hours minus 15 minutes)
   * or {@code cannot_message} for a skip, the platform's error text or
   * {@code interrupted} (a send that died midway, never sent again) for a
   * failure; {@code reason_label} = the skip in plain words, or the error
   * text; {@code clicked_at}, the first tap on the follow-up's link
   * button), {@code linked} ({@code true} when the answer carried a link
   * button that counts taps), {@code clicked_at} (the first tap on the DM's
   * link button, or {@code null}), {@code replied_at} (when the person
   * wrote back within 7 days of the answer, the first time only, or
   * {@code null}), {@code match} ({@code keyword} and {@code word} when the
   * text matched the keyword in another form, such as "link" written as
   * "LINKS"; {@code null} when it matched as written; {@code word} is
   * {@code null} on a {@code dm} or {@code story_reply} event when the key
   * lacks {@code inbox:read}), {@code created_at} and {@code sent_at}.
   */
  public JsonNode listEvents(String id) {
    return client.get("/automations/" + seg(id) + "/events");
  }

  /**
   * {@code GET /automations/:id/events?outcome=&filter=&limit=&offset=} -
   * the activity with filters. Query params: {@code outcome} ({@code sent} |
   * {@code skipped} | {@code failed} | {@code pending} | {@code queued} |
   * {@code opted_out} | {@code waiting} | {@code not_sent}: {@code skipped}
   * and {@code failed} together, the people who got no DM), {@code filter} ({@code clicked}:
   * people who tapped the DM's link button; {@code answered}: people who
   * wrote back within 7 days of the answer; another value is ignored),
   * {@code limit} (1 to
   * 100, default 25), {@code offset}. See {@link #listEvents(String)} for the
   * response shape ({@code data}, {@code counts}, {@code pagination}).
   */
  public JsonNode listEvents(String id, Map<String, Object> query) {
    return client.get("/automations/" + seg(id) + "/events", query);
  }

  /**
   * {@code GET /automations/:id/results} - how the automation did over the
   * last 30 days, step by step. Requires the {@code automations:read} scope;
   * {@code 404 not_found} when the automation is not in the key's workspace.
   *
   * <p>Returns {@code { data: { period, from, to, unit, time_zone, steps,
   * comments, not_sent, series, posts } }}: {@code steps} counts the events made in
   * the period ({@code commented}, {@code got_dm}, {@code tapped},
   * {@code got_link}, {@code followed}, {@code linked}, {@code clicked},
   * {@code follow_ups}, {@code follow_up_clicked}, {@code answered},
   * {@code variants}, {@code public_replies}); {@code comments} is the
   * number of comments on the automation's posts in the period
   * ({@code null} without a comment trigger); {@code not_sent} says why
   * people got no DM ({@code label}, {@code outcome}, {@code count}, most
   * first); {@code series} has one count per step per day ({@code day},
   * {@code sent}, {@code clicked} (first link taps), {@code commented},
   * {@code answered}, {@code not_sent}, {@code tapped}, {@code got_link},
   * {@code follow_ups}), or per week from Monday when {@code unit} is
   * {@code week} (period {@code all}), every day of the period present;
   * {@code posts} lists the posts that went live through OmniSocials on the
   * automation's channel in the period ({@code post_id}, {@code day},
   * {@code platform}, {@code kind}, {@code title}, {@code thumbnail} or
   * {@code null}; oldest first, at most 9, empty on X and without a comment
   * trigger).
   */
  public JsonNode results(String id) {
    return client.get("/automations/" + seg(id) + "/results");
  }

  /**
   * {@code GET /automations/:id/results?period=&time_zone=} - the results
   * of a chosen period. Query params: {@code period} ({@code 7d} |
   * {@code 30d} default | {@code all}, since the automation was made;
   * another value is a {@code 400 validation_error}) and {@code time_zone}
   * (an IANA name such as {@code Europe/Amsterdam}, default {@code UTC}: the
   * days of {@code series} are counted in it; an unknown zone falls back to
   * UTC, and the answer's {@code time_zone} says which one was used). See
   * {@link #results(String)} for the response shape.
   */
  public JsonNode results(String id, Map<String, Object> query) {
    return client.get("/automations/" + seg(id) + "/results", query);
  }

  /**
   * {@code GET /automations/:id/events/:event_id/story} - one person's whole
   * story with the automation, the dashboard's person panel. Take
   * {@code eventId} from {@link #listEvents(String, Map)} (its {@code filter}
   * {@code clicked} or {@code answered} lists the people who tapped or wrote
   * back). Requires the {@code automations:read} scope;
   * {@code 400 validation_error} when {@code eventId} is not a number,
   * {@code 404 not_found} when the automation is not in the key's workspace
   * or the event is not one of its events.
   *
   * <p>Returns {@code { data: { event_id, event, kind, said, post, dm,
   * messages } }}: {@code event} is the same object as one row of
   * {@link #listEvents(String)}; {@code kind} is {@code comment}, {@code dm}
   * or {@code story_reply}; {@code said} is what the person wrote;
   * {@code post} is the post the comment is on ({@code caption},
   * {@code thumbnail}; {@code null} for a DM or story reply); {@code dm} is
   * the automation's current DM ({@code text}, {@code button} label);
   * {@code messages} is the DM conversation from the comment to 8 days
   * later ({@code id}, {@code direction} {@code incoming} or
   * {@code outgoing}, {@code text}, {@code at}, {@code automation}).
   * {@code messages}, and {@code said} on a {@code dm} or
   * {@code story_reply}, are {@code null} unless the key has the
   * {@code inbox:read} scope.
   */
  public JsonNode eventStory(String id, String eventId) {
    return client.get("/automations/" + seg(id) + "/events/" + seg(eventId) + "/story");
  }
}
