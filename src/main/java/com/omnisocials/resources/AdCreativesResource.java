package com.omnisocials.resources;

import com.fasterxml.jackson.databind.JsonNode;
import com.omnisocials.OmniSocials;
import com.omnisocials.RetryPolicy;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ad creatives. Accessed via {@code client.ads().creatives()}.
 *
 * <p>The ad types of Ads &gt; Creatives, each with an example, and versions
 * made in the workspace's brand. A make gives 3 versions of one ad type. Each
 * made file is also in the media Library, so a post or an ad draft can use it:
 * put {@code media.url} in an ad of {@link AdDraftsResource#create(Map)}.
 * Facts are never made up: a name, a quote, a number, a price or a deadline
 * only comes from your brief, the brand kit or your posts; a missing fact
 * shows as a [placeholder].
 *
 * <p>A version (an {@code AdCreative}) has {@code id}, {@code batch_id},
 * {@code version}, {@code ad_type}, {@code type_name}, {@code example_id},
 * {@code status} ({@code making}, {@code ready} or {@code failed}),
 * {@code asset} ({@code image}, {@code video} or {@code carousel}),
 * {@code media} (null until ready: {@code kind}, {@code url}, {@code width},
 * {@code height}, {@code duration_s}, {@code poster_url}, {@code cards} for a
 * carousel, {@code library_ids}), {@code ad_text} ({@code primary_text},
 * {@code headline}; or null), {@code brief}, {@code error} ({@code code},
 * {@code message}; or null), {@code credits}, {@code source}
 * ({@code dashboard} or {@code api}) and {@code created_at}.
 */
public final class AdCreativesResource extends ApiResource {

  public AdCreativesResource(OmniSocials client) {
    super(client);
  }

  private static String creative(String creativeId) {
    return "/ads/creatives/" + seg(creativeId);
  }

  /**
   * {@code GET /ads/creatives/types} - the ad types you can make, each with one
   * example made for a made-up brand. {@code data} holds {@code items} (one
   * example per type; media urls are absolute), {@code taxonomy} (the word
   * lists), {@code makes} (per type: {@code asset}, {@code ratio},
   * {@code needs_picture}, {@code facts} = the brief must hold the real facts,
   * {@code cards}), {@code briefs} (a starting brief per type with the
   * workspace name), {@code blocked} (per type why it cannot be made on this
   * server right now; null = it can), {@code brand} (the name, website and
   * colours a make uses) and {@code pricing} ({@code versions_per_make},
   * {@code credits_per_version}, {@code credits_per_make}). Requires
   * {@code ads:read}.
   */
  public JsonNode types() {
    return client.get("/ads/creatives/types");
  }

  /**
   * {@code POST /ads/creatives} - make 3 versions of one ad type in your brand.
   * {@code adType} is a key of {@code makes} from {@link #types()};
   * {@code brief} (up to 1,500 characters, may be null) says what the ad should
   * say: start from {@code briefs[adType]}. Costs 1 credit per version (3 per
   * make) and is not retried after a 5xx or a timeout, like
   * {@link #make(Map)}. Requires {@code ads:write} and the {@code manage_ads}
   * permission.
   */
  public JsonNode make(String adType, String brief) {
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("ad_type", adType);
    if (brief != null) {
      params.put("brief", brief);
    }
    return make(params);
  }

  /**
   * {@code POST /ads/creatives} - make 3 versions of one ad type in your brand,
   * with the params {@code ad_type} (required, a key of {@code makes} from
   * {@link #types()}), {@code brief} (up to 1,500 characters: start from
   * {@code briefs[ad_type]} and fill in its lines for the types that need
   * facts) and {@code example_id} (an {@code items[].id} of the same type; the
   * type's own example by default). Answers at once (HTTP 202) with
   * {@code batch_id}, {@code credits_used} and the 3 versions in status
   * {@code making}: read them with {@link #list(Map)} and {@code batch_id}
   * until each is {@code ready} (usually 10 to 30 seconds) or {@code failed}
   * (its credit is given back).
   *
   * <p>Costs 1 credit per version (3 per make) from the organisation's balance:
   * {@code 402 insufficient_credits} when it is too low,
   * {@code 429 too_many_makes} after 20 makes in an hour per workspace,
   * {@code 503 copy_not_configured}, {@code pictures_not_configured} or
   * {@code queue_failed} when the make cannot start (nothing charged). Not
   * retried after a 5xx or a timeout (only after a 429): read the batch with
   * {@link #list(Map)} to see whether it started. Requires {@code ads:write}
   * and the {@code manage_ads} permission.
   */
  public JsonNode make(Map<String, Object> params) {
    return client.post("/ads/creatives", params, RetryPolicy.RATE_LIMIT_ONLY);
  }

  /**
   * {@code GET /ads/creatives} - the made versions of the workspace, newest
   * first, 30 at a time. Requires {@code ads:read}.
   */
  public JsonNode list() {
    return list(null);
  }

  /**
   * {@code GET /ads/creatives} - the made versions of the workspace (by a
   * person or through the API), newest first, as {@code creatives} and
   * {@code next_before}. Query (may be null): {@code batch_id} (the 3 versions
   * of one make), {@code limit} (30 by default, up to 60) and {@code before}
   * (a {@code created_at}, the {@code next_before} of the last page, for the
   * next page). Requires {@code ads:read}.
   */
  public JsonNode list(Map<String, Object> query) {
    return client.get("/ads/creatives", query);
  }

  /** {@code GET /ads/creatives/:id} - one made version. Requires {@code ads:read}. */
  public JsonNode get(String creativeId) {
    return client.get(creative(creativeId));
  }

  /**
   * {@code DELETE /ads/creatives/:id} - take a made version out of the list
   * ({@code data.removed} is true). Its files stay in the media Library, and
   * an ad that uses it keeps it. A version that is still {@code making} cannot
   * be removed. Requires {@code ads:write} and the {@code manage_ads}
   * permission.
   */
  public JsonNode delete(String creativeId) {
    return client.delete(creative(creativeId));
  }
}
