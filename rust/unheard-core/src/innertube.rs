use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha1::{Digest, Sha1};
use std::time::{SystemTime, UNIX_EPOCH};

use crate::auth::UNHEARD_API_BASE;
use crate::{build_http_client, CoreError};

const YTM_BASE: &str = "https://music.youtube.com/youtubei/v1";
const YT_BASE: &str = "https://www.youtube.com/youtubei/v1";
const YTM_ORIGIN: &str = "https://music.youtube.com";
const WEB_REMIX_VERSION: &str = "1.20250312.01.00";
const WEB_REMIX_UA: &str =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

static DURATION_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"^(?:(\d{1,2}):)?(\d{1,2}):(\d{2})$").unwrap());
static EXPIRE_PARAM_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"[?&]expire=(\d{9,12})").unwrap());
static GOOGLE_THUMB_SIZE_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"=w\d+-h\d+[^/]*$").unwrap());

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct Thumbnail {
    pub url: String,
    pub width: u32,
    pub height: u32,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct Track {
    pub video_id: String,
    pub title: String,
    pub artist: String,
    pub artist_id: Option<String>,
    pub album: Option<String>,
    pub album_id: Option<String>,
    pub duration_seconds: u32,
    pub duration_text: String,
    pub thumbnails: Vec<Thumbnail>,
    pub is_explicit: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum MediaItemKind {
    Song,
    Album,
    Artist,
    Playlist,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct MediaCollectionItem {
    pub browse_id: String,
    pub playlist_id: Option<String>,
    pub kind: MediaItemKind,
    pub title: String,
    pub subtitle: String,
    pub thumbnails: Vec<Thumbnail>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct HomeSection {
    pub title: String,
    pub tracks: Vec<Track>,
    pub collections: Vec<MediaCollectionItem>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct HomeFeed {
    pub sections: Vec<HomeSection>,
    pub continuation_token: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum SearchFilter {
    All,
    Songs,
    Albums,
    Artists,
    Playlists,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct SearchResult {
    pub query: String,
    pub filter: SearchFilter,
    pub tracks: Vec<Track>,
    pub collections: Vec<MediaCollectionItem>,
    pub continuation_token: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct BrowseDetails {
    pub browse_id: String,
    pub title: String,
    pub subtitle: String,
    pub description: Option<String>,
    pub thumbnails: Vec<Thumbnail>,
    pub tracks: Vec<Track>,
    pub related: Vec<MediaCollectionItem>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum AudioCodec {
    Opus,
    Aac,
    Unknown,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct StreamInfo {
    pub video_id: String,
    pub url: String,
    pub user_agent: String,
    pub mime_type: String,
    pub codec: AudioCodec,
    pub bitrate: u32,
    pub sample_rate_hz: u32,
    pub content_length: Option<u64>,
    pub expires_at_unix: u64,
    pub loudness_db: Option<f32>,
    pub client_used: String,
    pub playability_status: String,
}

fn unix_now() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(1_735_000_000)
}

fn extract_cookie_value(cookie_str: &str, name: &str) -> Option<String> {
    let prefix = format!("{}=", name);
    for part in cookie_str.split(';') {
        let trimmed = part.trim();
        if let Some(val) = trimmed.strip_prefix(&prefix) {
            if !val.is_empty() {
                return Some(val.to_string());
            }
        }
    }
    None
}

fn sha1_hex(input: &str) -> String {
    let mut hasher = Sha1::new();
    hasher.update(input.as_bytes());
    let digest = hasher.finalize();
    digest.iter().map(|b| format!("{:02x}", b)).collect()
}

/// Computes YouTube Music's SAPISIDHASH authorization header locally from the user's encrypted cookie.
pub fn compute_sapisidhash_header(cookie_str: &str, timestamp: u64) -> Option<String> {
    let sapisid = extract_cookie_value(cookie_str, "SAPISID")
        .or_else(|| extract_cookie_value(cookie_str, "__Secure-3PAPISID"))
        .or_else(|| extract_cookie_value(cookie_str, "__Secure-1PAPISID"))?;

    let main_hash = sha1_hex(&format!("{} {} {}", timestamp, sapisid, YTM_ORIGIN));
    let mut parts = vec![format!("SAPISIDHASH {}_{}", timestamp, main_hash)];

    if let Some(p1) = extract_cookie_value(cookie_str, "__Secure-1PAPISID") {
        let h1 = sha1_hex(&format!("{} {} {}", timestamp, p1, YTM_ORIGIN));
        parts.push(format!("SAPISID1PHASH {}_{}", timestamp, h1));
    }
    if let Some(p3) = extract_cookie_value(cookie_str, "__Secure-3PAPISID") {
        let h3 = sha1_hex(&format!("{} {} {}", timestamp, p3, YTM_ORIGIN));
        parts.push(format!("SAPISID3PHASH {}_{}", timestamp, h3));
    }

    Some(parts.join(" "))
}

fn web_remix_context(lang: &str) -> Value {
    let hl = if lang.trim().is_empty() { "es" } else { lang.trim() };
    json!({
        "client": {
            "clientName": "WEB_REMIX",
            "clientVersion": WEB_REMIX_VERSION,
            "hl": hl,
            "gl": "US",
            "platform": "MOBILE"
        },
        "user": {
            "lockedSafetyMode": false
        }
    })
}

fn post_ytm_json(
    base_url: &str,
    endpoint: &str,
    body: &Value,
    cookie: Option<&str>,
) -> Result<Value, CoreError> {
    let client = build_http_client(15)?;
    let url = format!("{}/{}?prettyPrint=false", base_url.trim_end_matches('/'), endpoint);

    let mut req = client
        .post(&url)
        .header("User-Agent", WEB_REMIX_UA)
        .header("Origin", YTM_ORIGIN)
        .header("Referer", "https://music.youtube.com/")
        .header("X-Origin", YTM_ORIGIN)
        .header("X-Youtube-Client-Name", "67")
        .header("X-Youtube-Client-Version", WEB_REMIX_VERSION)
        .header("Content-Type", "application/json");

    if let Some(raw_cookie) = cookie.map(str::trim).filter(|c| !c.is_empty()) {
        req = req
            .header("Cookie", raw_cookie)
            .header("X-Goog-AuthUser", "0");
        if let Some(auth) = compute_sapisidhash_header(raw_cookie, unix_now()) {
            req = req.header("Authorization", auth);
        }
        if let Some(visitor) = extract_cookie_value(raw_cookie, "VISITOR_INFO1_LIVE") {
            req = req.header("X-Goog-Visitor-Id", visitor);
        }
    }

    let resp = req.json(body).send().map_err(|e| CoreError::Network {
        reason: e.to_string(),
    })?;

    let status = resp.status().as_u16();
    let text = resp.text().map_err(|e| CoreError::Network {
        reason: e.to_string(),
    })?;

    if status == 401 || status == 403 {
        return Err(CoreError::Unauthorized {
            reason: format!("InnerTube unauthorized ({})", status),
        });
    }
    if !(200..=299).contains(&status) {
        return Err(CoreError::Api {
            status,
            reason: format!("InnerTube HTTP {}", status),
        });
    }

    serde_json::from_str(&text).map_err(|e| CoreError::Parse {
        reason: format!("Invalid InnerTube JSON: {}", e),
    })
}

// ============================================================================
// JSON Traversal Helpers
// ============================================================================

fn runs_text(v: &Value) -> String {
    if let Some(simple) = v.get("simpleText").and_then(Value::as_str) {
        return simple.trim().to_string();
    }
    if let Some(runs) = v.get("runs").and_then(Value::as_array) {
        return runs
            .iter()
            .filter_map(|r| r.get("text").and_then(Value::as_str))
            .collect::<String>()
            .trim()
            .to_string();
    }
    String::new()
}

pub fn parse_duration_text(text: &str) -> Option<u32> {
    let trimmed = text.trim();
    let caps = DURATION_RE.captures(trimmed)?;
    let hours = caps
        .get(1)
        .and_then(|m| m.as_str().parse::<u32>().ok())
        .unwrap_or(0);
    let mins = caps.get(2)?.as_str().parse::<u32>().ok()?;
    let secs = caps.get(3)?.as_str().parse::<u32>().ok()?;
    Some(hours * 3600 + mins * 60 + secs)
}

pub fn format_duration_seconds(total: u32) -> String {
    if total == 0 {
        return String::new();
    }
    let hrs = total / 3600;
    let mins = (total % 3600) / 60;
    let secs = total % 60;
    if hrs > 0 {
        format!("{}:{:02}:{:02}", hrs, mins, secs)
    } else {
        format!("{}:{:02}", mins, secs)
    }
}

fn extract_thumbnails(node: &Value) -> Vec<Thumbnail> {
    let arr_opt = node
        .pointer("/thumbnail/musicThumbnailRenderer/thumbnail/thumbnails")
        .and_then(Value::as_array)
        .or_else(|| {
            node.pointer("/thumbnailRenderer/musicThumbnailRenderer/thumbnail/thumbnails")
                .and_then(Value::as_array)
        })
        .or_else(|| {
            node.pointer("/foregroundThumbnail/musicThumbnailRenderer/thumbnail/thumbnails")
                .and_then(Value::as_array)
        })
        .or_else(|| node.pointer("/thumbnail/thumbnails").and_then(Value::as_array))
        .or_else(|| node.get("thumbnails").and_then(Value::as_array));

    let mut out: Vec<Thumbnail> = Vec::new();
    if let Some(arr) = arr_opt {
        for item in arr {
            if let Some(raw_url) = item.get("url").and_then(Value::as_str) {
                let url = if raw_url.starts_with("//") {
                    format!("https:{}", raw_url)
                } else {
                    raw_url.to_string()
                };
                let width = item.get("width").and_then(Value::as_u64).unwrap_or(120) as u32;
                let height = item.get("height").and_then(Value::as_u64).unwrap_or(120) as u32;
                out.push(Thumbnail { url, width, height });
            }
        }
    }

    // Ensure a high-res 544x544 variant exists for the Full-Screen Player if lh3 artwork is small
    if let Some(last) = out.last().cloned() {
        if last.width < 400
            && (last.url.contains("googleusercontent.com") || last.url.contains("ggpht.com"))
            && GOOGLE_THUMB_SIZE_RE.is_match(&last.url)
        {
            let hires = GOOGLE_THUMB_SIZE_RE
                .replace(&last.url, "=w544-h544-l90-rj")
                .to_string();
            out.push(Thumbnail {
                url: hires,
                width: 544,
                height: 544,
            });
        }
    }

    out
}

fn has_explicit_badge(node: &Value) -> bool {
    let check_arr = |arr: &Vec<Value>| -> bool {
        arr.iter().any(|b| {
            b.pointer("/musicInlineBadgeRenderer/icon/iconType")
                .and_then(Value::as_str)
                .map(|t| t.contains("EXPLICIT"))
                .unwrap_or(false)
        })
    };
    node.get("badges")
        .and_then(Value::as_array)
        .map(check_arr)
        .unwrap_or(false)
        || node
            .get("subtitleBadges")
            .and_then(Value::as_array)
            .map(check_arr)
            .unwrap_or(false)
}

enum ParsedMediaNode {
    TrackItem(Track),
    CollectionItem(MediaCollectionItem),
}

fn classify_browse_kind(browse_id: &str, page_type: Option<&str>) -> MediaItemKind {
    if let Some(pt) = page_type {
        if pt.contains("ALBUM") || pt.contains("AUDIOBOOK") {
            return MediaItemKind::Album;
        }
        if pt.contains("ARTIST") || pt.contains("USER_CHANNEL") {
            return MediaItemKind::Artist;
        }
        if pt.contains("PLAYLIST") {
            return MediaItemKind::Playlist;
        }
    }
    if browse_id.starts_with("MPREb_") || browse_id.starts_with("OLAK5uy_") {
        MediaItemKind::Album
    } else if browse_id.starts_with("UC") || browse_id.starts_with("FEmusic_library_privately_owned_artist") {
        MediaItemKind::Artist
    } else {
        MediaItemKind::Playlist
    }
}

fn parse_responsive_list_item(
    item: &Value,
    fallback_artist: Option<&str>,
    fallback_album: Option<&str>,
    fallback_thumbs: &[Thumbnail],
) -> Option<ParsedMediaNode> {
    let flex_cols = item.get("flexColumns").and_then(Value::as_array)?;
    let first_text_node = flex_cols
        .first()
        .and_then(|c| c.pointer("/musicResponsiveListItemFlexColumnRenderer/text"))?;
    let title = runs_text(first_text_node);
    if title.is_empty() {
        return None;
    }

    let video_id = item
        .pointer("/playlistItemData/videoId")
        .and_then(Value::as_str)
        .or_else(|| {
            item.pointer("/overlay/musicItemThumbnailOverlayRenderer/content/musicPlayButtonRenderer/playNavigationEndpoint/watchEndpoint/videoId")
                .and_then(Value::as_str)
        })
        .or_else(|| {
            first_text_node
                .pointer("/runs/0/navigationEndpoint/watchEndpoint/videoId")
                .and_then(Value::as_str)
        })
        .or_else(|| {
            item.pointer("/navigationEndpoint/watchEndpoint/videoId")
                .and_then(Value::as_str)
        })
        .filter(|id| id.len() == 11)
        .map(str::to_string);

    let mut thumbs = extract_thumbnails(item);
    if thumbs.is_empty() && !fallback_thumbs.is_empty() {
        thumbs = fallback_thumbs.to_vec();
    }

    // Collect metadata runs across remaining flexColumns + fixedColumns
    let mut artist = String::new();
    let mut artist_id: Option<String> = None;
    let mut album: Option<String> = None;
    let mut album_id: Option<String> = None;
    let mut duration_sec: u32 = 0;
    let mut duration_text = String::new();
    let mut subtitle_parts: Vec<String> = Vec::new();

    for col in flex_cols.iter().skip(1) {
        if let Some(runs) = col
            .pointer("/musicResponsiveListItemFlexColumnRenderer/text/runs")
            .and_then(Value::as_array)
        {
            for r in runs {
                let txt = r.get("text").and_then(Value::as_str).unwrap_or("").trim();
                if txt.is_empty() || txt == "•" || txt == "·" || txt == "&" || txt == "," {
                    continue;
                }
                if let Some(sec) = parse_duration_text(txt) {
                    duration_sec = sec;
                    duration_text = txt.to_string();
                    continue;
                }
                let bid = r
                    .pointer("/navigationEndpoint/browseEndpoint/browseId")
                    .and_then(Value::as_str);
                let ptype = r
                    .pointer("/navigationEndpoint/browseEndpoint/browseEndpointContextSupportedConfigs/browseEndpointContextMusicConfig/pageType")
                    .and_then(Value::as_str);

                if let Some(b) = bid {
                    match classify_browse_kind(b, ptype) {
                        MediaItemKind::Artist => {
                            if artist.is_empty() {
                                artist = txt.to_string();
                                artist_id = Some(b.to_string());
                            }
                        }
                        MediaItemKind::Album => {
                            album = Some(txt.to_string());
                            album_id = Some(b.to_string());
                        }
                        _ => {}
                    }
                }
                subtitle_parts.push(txt.to_string());
            }
        }
    }

    if let Some(fixed_cols) = item.get("fixedColumns").and_then(Value::as_array) {
        for col in fixed_cols {
            let tnode = col.pointer("/musicResponsiveListItemFixedColumnRenderer/text");
            if let Some(tn) = tnode {
                let txt = runs_text(tn);
                if let Some(sec) = parse_duration_text(&txt) {
                    duration_sec = sec;
                    duration_text = txt;
                }
            }
        }
    }

    if let Some(vid) = video_id {
        if artist.is_empty() {
            artist = subtitle_parts
                .iter()
                .find(|s| {
                    let lower = s.to_lowercase();
                    lower != "song"
                        && lower != "canción"
                        && lower != "video"
                        && lower != "vídeo"
                        && parse_duration_text(s).is_none()
                })
                .cloned()
                .or_else(|| fallback_artist.map(str::to_string))
                .unwrap_or_else(|| "YouTube Music".to_string());
        }
        if album.is_none() {
            album = fallback_album.map(str::to_string);
        }
        if thumbs.is_empty() {
            thumbs.push(Thumbnail {
                url: format!("https://i.ytimg.com/vi/{}/hqdefault.jpg", vid),
                width: 480,
                height: 360,
            });
        }
        return Some(ParsedMediaNode::TrackItem(Track {
            video_id: vid,
            title,
            artist,
            artist_id,
            album,
            album_id,
            duration_seconds: duration_sec,
            duration_text,
            thumbnails: thumbs,
            is_explicit: has_explicit_badge(item),
        }));
    }

    // Otherwise check browseEndpoint for Album / Artist / Playlist
    let browse_ep = item
        .pointer("/navigationEndpoint/browseEndpoint")
        .or_else(|| first_text_node.pointer("/runs/0/navigationEndpoint/browseEndpoint"))?;
    let browse_id = browse_ep.get("browseId").and_then(Value::as_str)?.to_string();
    let page_type = browse_ep
        .pointer("/browseEndpointContextSupportedConfigs/browseEndpointContextMusicConfig/pageType")
        .and_then(Value::as_str);
    let kind = classify_browse_kind(&browse_id, page_type);
    let playlist_id = item
        .pointer("/overlay/musicItemThumbnailOverlayRenderer/content/musicPlayButtonRenderer/playNavigationEndpoint/watchPlaylistEndpoint/playlistId")
        .and_then(Value::as_str)
        .map(str::to_string);

    Some(ParsedMediaNode::CollectionItem(MediaCollectionItem {
        browse_id,
        playlist_id,
        kind,
        title,
        subtitle: subtitle_parts.join(" · "),
        thumbnails: thumbs,
    }))
}

fn parse_two_row_item(item: &Value) -> Option<ParsedMediaNode> {
    let title = item.get("title").map(runs_text).unwrap_or_default();
    if title.is_empty() {
        return None;
    }
    let subtitle = item.get("subtitle").map(runs_text).unwrap_or_default();
    let mut thumbs = extract_thumbnails(item);

    // Check if this card plays a direct song/video
    if let Some(vid) = item
        .pointer("/navigationEndpoint/watchEndpoint/videoId")
        .and_then(Value::as_str)
        .or_else(|| {
            item.pointer("/thumbnailOverlay/musicItemThumbnailOverlayRenderer/content/musicPlayButtonRenderer/playNavigationEndpoint/watchEndpoint/videoId")
                .and_then(Value::as_str)
        })
        .filter(|id| id.len() == 11)
    {
        let artist = item
            .pointer("/subtitle/runs")
            .and_then(Value::as_array)
            .and_then(|runs| {
                runs.iter()
                    .map(|r| r.get("text").and_then(Value::as_str).unwrap_or("").trim())
                    .find(|t| !t.is_empty() && *t != "•" && *t != "·" && *t != "Song" && *t != "Canción")
            })
            .unwrap_or(&subtitle)
            .to_string();

        if thumbs.is_empty() {
            thumbs.push(Thumbnail {
                url: format!("https://i.ytimg.com/vi/{}/hqdefault.jpg", vid),
                width: 480,
                height: 360,
            });
        }

        return Some(ParsedMediaNode::TrackItem(Track {
            video_id: vid.to_string(),
            title,
            artist: if artist.is_empty() {
                "YouTube Music".to_string()
            } else {
                artist
            },
            artist_id: None,
            album: None,
            album_id: None,
            duration_seconds: 0,
            duration_text: String::new(),
            thumbnails: thumbs,
            is_explicit: has_explicit_badge(item),
        }));
    }

    if let Some(browse_ep) = item.pointer("/navigationEndpoint/browseEndpoint") {
        if let Some(browse_id) = browse_ep.get("browseId").and_then(Value::as_str) {
            let page_type = browse_ep
                .pointer("/browseEndpointContextSupportedConfigs/browseEndpointContextMusicConfig/pageType")
                .and_then(Value::as_str);
            let kind = classify_browse_kind(browse_id, page_type);
            let playlist_id = item
                .pointer("/thumbnailOverlay/musicItemThumbnailOverlayRenderer/content/musicPlayButtonRenderer/playNavigationEndpoint/watchPlaylistEndpoint/playlistId")
                .and_then(Value::as_str)
                .map(str::to_string);

            return Some(ParsedMediaNode::CollectionItem(MediaCollectionItem {
                browse_id: browse_id.to_string(),
                playlist_id,
                kind,
                title,
                subtitle,
                thumbnails: thumbs,
            }));
        }
    }

    // Mix / Radio card with watchPlaylistEndpoint only
    if let Some(pl_id) = item
        .pointer("/navigationEndpoint/watchPlaylistEndpoint/playlistId")
        .and_then(Value::as_str)
    {
        let browse_id = if pl_id.starts_with("VL") {
            pl_id.to_string()
        } else {
            format!("VL{}", pl_id)
        };
        return Some(ParsedMediaNode::CollectionItem(MediaCollectionItem {
            browse_id,
            playlist_id: Some(pl_id.to_string()),
            kind: MediaItemKind::Playlist,
            title,
            subtitle,
            thumbnails: thumbs,
        }));
    }

    None
}

fn collect_shelves_from_value(
    root: &Value,
    sections: &mut Vec<HomeSection>,
    fallback_artist: Option<&str>,
    fallback_album: Option<&str>,
    fallback_thumbs: &[Thumbnail],
) {
    match root {
        Value::Object(map) => {
            if let Some(shelf) = map
                .get("musicCarouselShelfRenderer")
                .or_else(|| map.get("musicShelfRenderer"))
                .or_else(|| map.get("musicPlaylistShelfRenderer"))
                .or_else(|| map.get("gridRenderer"))
            {
                let title = shelf
                    .pointer("/header/musicCarouselShelfBasicHeaderRenderer/title")
                    .or_else(|| shelf.pointer("/header/gridHeaderRenderer/title"))
                    .or_else(|| shelf.get("title"))
                    .map(runs_text)
                    .unwrap_or_default();

                let mut tracks = Vec::new();
                let mut collections = Vec::new();

                let items_opt = shelf
                    .get("contents")
                    .and_then(Value::as_array)
                    .or_else(|| shelf.get("items").and_then(Value::as_array));

                if let Some(items) = items_opt {
                    for entry in items {
                        if let Some(rli) = entry.get("musicResponsiveListItemRenderer") {
                            match parse_responsive_list_item(
                                rli,
                                fallback_artist,
                                fallback_album,
                                fallback_thumbs,
                            ) {
                                Some(ParsedMediaNode::TrackItem(t)) => tracks.push(t),
                                Some(ParsedMediaNode::CollectionItem(c)) => collections.push(c),
                                None => {}
                            }
                        } else if let Some(tri) = entry.get("musicTwoRowItemRenderer") {
                            match parse_two_row_item(tri) {
                                Some(ParsedMediaNode::TrackItem(t)) => tracks.push(t),
                                Some(ParsedMediaNode::CollectionItem(c)) => collections.push(c),
                                None => {}
                            }
                        }
                    }
                }

                if !tracks.is_empty() || !collections.is_empty() {
                    sections.push(HomeSection {
                        title,
                        tracks,
                        collections,
                    });
                }
                return;
            }

            for val in map.values() {
                collect_shelves_from_value(
                    val,
                    sections,
                    fallback_artist,
                    fallback_album,
                    fallback_thumbs,
                );
            }
        }
        Value::Array(arr) => {
            for val in arr {
                collect_shelves_from_value(
                    val,
                    sections,
                    fallback_artist,
                    fallback_album,
                    fallback_thumbs,
                );
            }
        }
        _ => {}
    }
}

fn find_continuation_token(root: &Value) -> Option<String> {
    if let Some(tok) = root
        .pointer("/nextContinuationData/continuation")
        .and_then(Value::as_str)
    {
        return Some(tok.to_string());
    }
    match root {
        Value::Object(map) => {
            for v in map.values() {
                if let Some(found) = find_continuation_token(v) {
                    return Some(found);
                }
            }
            None
        }
        Value::Array(arr) => arr.iter().find_map(find_continuation_token),
        _ => None,
    }
}

// ============================================================================
// 1. Home Feed & User Library
// ============================================================================

pub fn parse_home_feed_json(json_val: &Value) -> HomeFeed {
    let mut sections = Vec::new();
    collect_shelves_from_value(json_val, &mut sections, None, None, &[]);
    let continuation_token = find_continuation_token(json_val);
    HomeFeed {
        sections,
        continuation_token,
    }
}

#[uniffi::export]
pub fn get_home_feed(cookie: Option<String>, lang: String) -> Result<HomeFeed, CoreError> {
    let body = json!({
        "context": web_remix_context(&lang),
        "browseId": "FEmusic_home"
    });
    let json_val = post_ytm_json(YTM_BASE, "browse", &body, cookie.as_deref())?;
    let mut feed = parse_home_feed_json(&json_val);

    // Fallback to charts/explore if regional anonymous home returned empty shelves
    if feed.sections.is_empty() {
        let explore_body = json!({
            "context": web_remix_context(&lang),
            "browseId": "FEmusic_charts"
        });
        if let Ok(charts_val) = post_ytm_json(YTM_BASE, "browse", &explore_body, cookie.as_deref())
        {
            feed = parse_home_feed_json(&charts_val);
        }
    }

    Ok(feed)
}

#[uniffi::export]
pub fn get_user_library(cookie: String, lang: String) -> Result<HomeFeed, CoreError> {
    let trimmed = cookie.trim();
    if trimmed.is_empty() {
        return Err(CoreError::Unauthorized {
            reason: "YouTube Music cookie is required to load personal library".to_string(),
        });
    }

    let mut combined_sections: Vec<HomeSection> = Vec::new();

    // 1. Liked songs ("VLLM")
    let liked_body = json!({
        "context": web_remix_context(&lang),
        "browseId": "VLLM"
    });
    if let Ok(liked_val) = post_ytm_json(YTM_BASE, "browse", &liked_body, Some(trimmed)) {
        let mut liked_sections = Vec::new();
        collect_shelves_from_value(&liked_val, &mut liked_sections, None, None, &[]);
        let liked_tracks: Vec<Track> = liked_sections
            .into_iter()
            .flat_map(|s| s.tracks)
            .take(40)
            .collect();
        if !liked_tracks.is_empty() {
            combined_sections.push(HomeSection {
                title: "Liked Music".to_string(),
                tracks: liked_tracks,
                collections: Vec::new(),
            });
        }
    }

    // 2. Saved & created playlists ("FEmusic_liked_playlists")
    let pl_body = json!({
        "context": web_remix_context(&lang),
        "browseId": "FEmusic_liked_playlists"
    });
    if let Ok(pl_val) = post_ytm_json(YTM_BASE, "browse", &pl_body, Some(trimmed)) {
        let mut pl_sections = Vec::new();
        collect_shelves_from_value(&pl_val, &mut pl_sections, None, None, &[]);
        let playlists: Vec<MediaCollectionItem> = pl_sections
            .into_iter()
            .flat_map(|s| s.collections)
            .filter(|c| c.browse_id != "VLLM" && c.browse_id != "VLSE")
            .collect();
        if !playlists.is_empty() {
            combined_sections.push(HomeSection {
                title: "Playlists".to_string(),
                tracks: Vec::new(),
                collections: playlists,
            });
        }
    }

    Ok(HomeFeed {
        sections: combined_sections,
        continuation_token: None,
    })
}

// ============================================================================
// 2. Search & Live Suggestions
// ============================================================================

fn search_filter_params(filter: SearchFilter) -> Option<&'static str> {
    match filter {
        SearchFilter::All => None,
        SearchFilter::Songs => Some("EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"),
        SearchFilter::Albums => Some("EgWKAQIYAWoKEAkQBRAKEAMQBA%3D%3D"),
        SearchFilter::Artists => Some("EgWKAQIgAWoKEAkQBRAKEAMQBA%3D%3D"),
        SearchFilter::Playlists => Some("EgeKAQQoADgBagwQDhAKEAMQBRAJEAQ%3D"),
    }
}

#[uniffi::export]
pub fn search_music(
    query: String,
    filter: SearchFilter,
    cookie: Option<String>,
) -> Result<SearchResult, CoreError> {
    let cleaned = query.trim();
    if cleaned.is_empty() {
        return Err(CoreError::InvalidInput {
            reason: "Search query cannot be empty".to_string(),
        });
    }

    let mut body = json!({
        "context": web_remix_context("es"),
        "query": cleaned,
    });
    if let Some(params) = search_filter_params(filter) {
        body["params"] = Value::String(params.to_string());
    }

    let json_val = post_ytm_json(YTM_BASE, "search", &body, cookie.as_deref())?;
    let mut sections = Vec::new();
    collect_shelves_from_value(&json_val, &mut sections, None, None, &[]);

    let mut tracks = Vec::new();
    let mut collections = Vec::new();
    for sec in sections {
        tracks.extend(sec.tracks);
        collections.extend(sec.collections);
    }

    Ok(SearchResult {
        query: cleaned.to_string(),
        filter,
        tracks,
        collections,
        continuation_token: find_continuation_token(&json_val),
    })
}

#[uniffi::export]
pub fn get_search_suggestions(query: String) -> Result<Vec<String>, CoreError> {
    let cleaned = query.trim();
    if cleaned.is_empty() {
        return Ok(Vec::new());
    }
    let body = json!({
        "context": web_remix_context("es"),
        "input": cleaned
    });
    let json_val = post_ytm_json(YTM_BASE, "music/get_search_suggestions", &body, None)?;
    Ok(parse_suggestions_json(&json_val))
}

pub fn parse_suggestions_json(root: &Value) -> Vec<String> {
    let mut suggestions = Vec::new();
    fn walk(v: &Value, out: &mut Vec<String>) {
        match v {
            Value::Object(map) => {
                if let Some(sr) = map
                    .get("searchSuggestionRenderer")
                    .or_else(|| map.get("historySuggestionRenderer"))
                {
                    if let Some(q) = sr
                        .pointer("/navigationEndpoint/searchEndpoint/query")
                        .and_then(Value::as_str)
                    {
                        let trimmed = q.trim().to_string();
                        if !trimmed.is_empty() && !out.contains(&trimmed) {
                            out.push(trimmed);
                        }
                    } else if let Some(sug) = sr.get("suggestion") {
                        let txt = runs_text(sug);
                        if !txt.is_empty() && !out.contains(&txt) {
                            out.push(txt);
                        }
                    }
                    return;
                }
                for val in map.values() {
                    walk(val, out);
                }
            }
            Value::Array(arr) => {
                for val in arr {
                    walk(val, out);
                }
            }
            _ => {}
        }
    }
    walk(root, &mut suggestions);
    suggestions.truncate(8);
    suggestions
}

// ============================================================================
// 3. Browse Details (Albums, Artists, Playlists)
// ============================================================================

fn normalize_browse_id(raw: &str) -> String {
    let trimmed = raw.trim();
    if (trimmed.starts_with("PL")
        || trimmed.starts_with("OLAK5uy_")
        || trimmed.starts_with("RD")
        || trimmed == "LM")
        && !trimmed.starts_with("VL")
    {
        format!("VL{}", trimmed)
    } else {
        trimmed.to_string()
    }
}

fn find_header_metadata(root: &Value) -> (String, String, Option<String>, Vec<Thumbnail>) {
    fn search_header(v: &Value) -> Option<(String, String, Option<String>, Vec<Thumbnail>)> {
        match v {
            Value::Object(map) => {
                for key in [
                    "musicResponsiveHeaderRenderer",
                    "musicDetailHeaderRenderer",
                    "musicImmersiveHeaderRenderer",
                    "musicVisualHeaderRenderer",
                    "musicEditablePlaylistDetailHeaderRenderer",
                ] {
                    if let Some(hdr) = map.get(key) {
                        let inner = hdr
                            .pointer("/header/musicResponsiveHeaderRenderer")
                            .or_else(|| hdr.pointer("/header/musicDetailHeaderRenderer"))
                            .unwrap_or(hdr);
                        let title = inner.get("title").map(runs_text).unwrap_or_default();
                        if !title.is_empty() {
                            let strapline = inner
                                .get("straplineTextOne")
                                .map(runs_text)
                                .unwrap_or_default();
                            let sub = inner.get("subtitle").map(runs_text).unwrap_or_default();
                            let combined_sub = match (strapline.is_empty(), sub.is_empty()) {
                                (false, false) => format!("{} · {}", strapline, sub),
                                (false, true) => strapline,
                                _ => sub,
                            };
                            let desc = inner
                                .pointer("/description/musicDescriptionShelfRenderer/description")
                                .or_else(|| inner.get("description"))
                                .map(runs_text)
                                .filter(|s| !s.is_empty());
                            let thumbs = extract_thumbnails(inner);
                            return Some((title, combined_sub, desc, thumbs));
                        }
                    }
                }
                for val in map.values() {
                    if let Some(found) = search_header(val) {
                        return Some(found);
                    }
                }
                None
            }
            Value::Array(arr) => arr.iter().find_map(search_header),
            _ => None,
        }
    }

    search_header(root).unwrap_or_else(|| (String::new(), String::new(), None, Vec::new()))
}

#[uniffi::export]
pub fn get_browse_details(
    browse_id: String,
    cookie: Option<String>,
) -> Result<BrowseDetails, CoreError> {
    let normalized = normalize_browse_id(&browse_id);
    if normalized.is_empty() {
        return Err(CoreError::InvalidInput {
            reason: "browse_id cannot be empty".to_string(),
        });
    }

    let body = json!({
        "context": web_remix_context("es"),
        "browseId": normalized
    });
    let json_val = post_ytm_json(YTM_BASE, "browse", &body, cookie.as_deref())?;
    let (title, subtitle, description, thumbnails) = find_header_metadata(&json_val);

    let fallback_artist = subtitle
        .split('·')
        .next()
        .map(str::trim)
        .filter(|s| !s.is_empty());
    let fallback_album = if normalized.starts_with("MPREb_") || normalized.starts_with("VLOLAK5uy_")
    {
        Some(title.as_str()).filter(|s| !s.is_empty())
    } else {
        None
    };

    let mut sections = Vec::new();
    collect_shelves_from_value(
        &json_val,
        &mut sections,
        fallback_artist,
        fallback_album,
        &thumbnails,
    );

    let mut tracks = Vec::new();
    let mut related = Vec::new();
    for sec in sections {
        tracks.extend(sec.tracks);
        related.extend(sec.collections);
    }

    Ok(BrowseDetails {
        browse_id: normalized,
        title: if title.is_empty() {
            "YouTube Music".to_string()
        } else {
            title
        },
        subtitle,
        description,
        thumbnails,
        tracks,
        related,
    })
}

// ============================================================================
// 4. Up Next / Radio Automix Queue
// ============================================================================

pub fn parse_up_next_json(root: &Value) -> Vec<Track> {
    let mut tracks = Vec::new();
    fn walk_panel(v: &Value, out: &mut Vec<Track>) {
        match v {
            Value::Object(map) => {
                if let Some(pvr) = map.get("playlistPanelVideoRenderer") {
                    if let Some(vid) = pvr
                        .get("videoId")
                        .and_then(Value::as_str)
                        .filter(|s| s.len() == 11)
                    {
                        let title = pvr.get("title").map(runs_text).unwrap_or_default();
                        if !title.is_empty() {
                            let byline = pvr
                                .get("longBylineText")
                                .or_else(|| pvr.get("shortBylineText"))
                                .map(runs_text)
                                .unwrap_or_default();
                            let artist = byline
                                .split(['•', '·'])
                                .next()
                                .map(str::trim)
                                .filter(|s| !s.is_empty())
                                .unwrap_or("YouTube Music")
                                .to_string();
                            let album = byline
                                .split(['•', '·'])
                                .nth(1)
                                .map(str::trim)
                                .filter(|s| !s.is_empty())
                                .map(str::to_string);
                            let dur_txt = pvr.get("lengthText").map(runs_text).unwrap_or_default();
                            let dur_sec = parse_duration_text(&dur_txt).unwrap_or(0);
                            let mut thumbs = extract_thumbnails(pvr);
                            if thumbs.is_empty() {
                                thumbs.push(Thumbnail {
                                    url: format!("https://i.ytimg.com/vi/{}/hqdefault.jpg", vid),
                                    width: 480,
                                    height: 360,
                                });
                            }
                            out.push(Track {
                                video_id: vid.to_string(),
                                title,
                                artist,
                                artist_id: None,
                                album,
                                album_id: None,
                                duration_seconds: dur_sec,
                                duration_text: dur_txt,
                                thumbnails: thumbs,
                                is_explicit: has_explicit_badge(pvr),
                            });
                        }
                    }
                    return;
                }
                for val in map.values() {
                    walk_panel(val, out);
                }
            }
            Value::Array(arr) => {
                for val in arr {
                    walk_panel(val, out);
                }
            }
            _ => {}
        }
    }
    walk_panel(root, &mut tracks);
    tracks
}

#[uniffi::export]
pub fn get_up_next(video_id: String, cookie: Option<String>) -> Result<Vec<Track>, CoreError> {
    let vid = video_id.trim();
    if vid.len() != 11 {
        return Err(CoreError::InvalidInput {
            reason: "video_id must be 11 characters".to_string(),
        });
    }

    let body = json!({
        "context": web_remix_context("es"),
        "videoId": vid,
        "playlistId": format!("RDAMVM{}", vid),
        "isAudioOnly": true,
        "enablePersistentPlaylistPanel": true
    });

    let json_val = post_ytm_json(YTM_BASE, "next", &body, cookie.as_deref())?;
    Ok(parse_up_next_json(&json_val))
}

// ============================================================================
// 5. Multi-Client Direct Audio Stream Resolver
// ============================================================================

struct PlayerClientProfile {
    name: &'static str,
    endpoint_base: &'static str,
    client_id_header: &'static str,
    client_version: &'static str,
    user_agent: &'static str,
    send_cookie: bool,
    origin_header: Option<&'static str>,
    context_json: Value,
}

fn mobile_player_profiles() -> Vec<PlayerClientProfile> {
    vec![
        PlayerClientProfile {
            name: "ANDROID_VR",
            endpoint_base: YT_BASE,
            client_id_header: "28",
            client_version: "1.60.19",
            user_agent: "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            send_cookie: false,
            origin_header: None,
            context_json: json!({
                "client": {
                    "clientName": "ANDROID_VR",
                    "clientVersion": "1.60.19",
                    "deviceMake": "Oculus",
                    "deviceModel": "Quest 3",
                    "androidSdkVersion": 32,
                    "osName": "Android",
                    "osVersion": "12L",
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "IOS",
            endpoint_base: YT_BASE,
            client_id_header: "5",
            client_version: "20.03.02",
            user_agent: "com.google.ios.youtube/20.03.02 (iPhone16,2; U; CPU iOS 18_2_1 like Mac OS X;)",
            send_cookie: false,
            origin_header: None,
            context_json: json!({
                "client": {
                    "clientName": "IOS",
                    "clientVersion": "20.03.02",
                    "deviceMake": "Apple",
                    "deviceModel": "iPhone16,2",
                    "osName": "iPhone",
                    "osVersion": "18.2.1.22C161",
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "ANDROID_MUSIC",
            endpoint_base: YTM_BASE,
            client_id_header: "21",
            client_version: "7.27.52",
            user_agent: "com.google.android.apps.youtube.music/7.27.52 (Linux; U; Android 14; en_US; Pixel 8 Build/UQ1A.240205.004) gzip",
            send_cookie: true,
            origin_header: Some(YTM_ORIGIN),
            context_json: json!({
                "client": {
                    "clientName": "ANDROID_MUSIC",
                    "clientVersion": "7.27.52",
                    "androidSdkVersion": 34,
                    "osName": "Android",
                    "osVersion": "14",
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            endpoint_base: YT_BASE,
            client_id_header: "85",
            client_version: "2.0",
            user_agent: "Mozilla/5.0 (PlayStation; PlayStation 5/6.02) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.4 Safari/605.1.15",
            send_cookie: true,
            origin_header: Some("https://www.youtube.com"),
            context_json: json!({
                "client": {
                    "clientName": "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                    "clientVersion": "2.0",
                    "hl": "en",
                    "gl": "US"
                },
                "thirdParty": {
                    "embedUrl": "https://www.youtube.com"
                }
            }),
        },
    ]
}

fn extract_expire_unix(url: &str) -> u64 {
    EXPIRE_PARAM_RE
        .captures(url)
        .and_then(|c| c.get(1))
        .and_then(|m| m.as_str().parse::<u64>().ok())
        .unwrap_or_else(|| unix_now() + 18_000)
}

fn extract_playability_summary(player_json: &Value) -> String {
    let status = player_json
        .pointer("/playabilityStatus/status")
        .and_then(Value::as_str)
        .unwrap_or("UNKNOWN");
    let reason = player_json
        .pointer("/playabilityStatus/reason")
        .and_then(Value::as_str)
        .unwrap_or("")
        .trim();
    if reason.is_empty() {
        status.to_string()
    } else {
        format!("{}: {}", status, reason)
    }
}

pub fn select_best_audio_stream_from_player_json(
    video_id: &str,
    player_json: &Value,
    user_agent: &str,
    client_name: &str,
) -> Result<StreamInfo, String> {
    let status = player_json
        .pointer("/playabilityStatus/status")
        .and_then(Value::as_str)
        .unwrap_or("UNKNOWN");
    if status != "OK" {
        return Err(extract_playability_summary(player_json));
    }

    let loudness_db = player_json
        .pointer("/playerConfig/audioConfig/loudnessDb")
        .and_then(Value::as_f64)
        .map(|v| v as f32);

    let adaptive = player_json
        .pointer("/streamingData/adaptiveFormats")
        .and_then(Value::as_array)
        .ok_or_else(|| "NO_ADAPTIVE_FORMATS".to_string())?;

    let mut best_score: i64 = -1;
    let mut best_stream: Option<StreamInfo> = None;

    for fmt in adaptive {
        let raw_mime = fmt.get("mimeType").and_then(Value::as_str).unwrap_or("");
        let clean_mime = raw_mime.split(';').next().unwrap_or(raw_mime).trim();
        // Explicitly filter to direct playable audio/mp4 (m4a) or audio/webm (opus)
        if clean_mime != "audio/mp4" && clean_mime != "audio/webm" {
            continue;
        }
        // Only direct URLs (skip ciphered signatureCipher formats)
        let stream_url = match fmt.get("url").and_then(Value::as_str) {
            Some(u) if !u.trim().is_empty() => u.trim().to_string(),
            _ => continue,
        };

        let bitrate_bps = fmt.get("bitrate").and_then(Value::as_u64).unwrap_or(128_000);
        let sample_rate_hz = fmt
            .get("audioSampleRate")
            .and_then(Value::as_str)
            .and_then(|s| s.parse::<u32>().ok())
            .unwrap_or(48_000);
        let content_length = fmt
            .get("contentLength")
            .and_then(Value::as_str)
            .and_then(|s| s.parse::<u64>().ok());

        let codec = if raw_mime.contains("opus") || clean_mime == "audio/webm" {
            AudioCodec::Opus
        } else if raw_mime.contains("mp4a") || clean_mime == "audio/mp4" {
            AudioCodec::Aac
        } else {
            AudioCodec::Unknown
        };

        let is_drc = fmt
            .pointer("/audioTrack/audioIsDefault")
            .and_then(Value::as_bool)
            .map(|d| !d)
            .unwrap_or(false);
        let codec_bonus: i64 = match codec {
            AudioCodec::Opus => 25_000,
            AudioCodec::Aac => 18_000,
            AudioCodec::Unknown => 0,
        };
        let drc_penalty: i64 = if is_drc { -40_000 } else { 0 };
        let score = (bitrate_bps as i64) + codec_bonus + drc_penalty;

        if score > best_score {
            best_score = score;
            best_stream = Some(StreamInfo {
                video_id: video_id.to_string(),
                expires_at_unix: extract_expire_unix(&stream_url),
                url: stream_url,
                user_agent: user_agent.to_string(),
                mime_type: clean_mime.to_string(),
                codec,
                bitrate: bitrate_bps as u32,
                sample_rate_hz,
                content_length,
                loudness_db,
                client_used: client_name.to_string(),
                playability_status: "OK".to_string(),
            });
        }
    }

    best_stream.ok_or_else(|| "CIPHERED_OR_EMPTY_AUDIO_FORMATS".to_string())
}

#[derive(Debug, Deserialize)]
struct WorkerAudioFallback {
    url: Option<String>,
    #[serde(rename = "mimeType")]
    mime_type: Option<String>,
}

fn resolve_via_unheard_worker(
    client: &reqwest::blocking::Client,
    video_id: &str,
) -> Option<StreamInfo> {
    let url = format!("{}/api/audio/{}", UNHEARD_API_BASE, video_id);
    let resp = client.get(url).send().ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let parsed: WorkerAudioFallback = resp.json().ok()?;
    let stream_url = parsed.url.filter(|u| !u.trim().is_empty())?;
    let raw_mime = parsed
        .mime_type
        .unwrap_or_else(|| "audio/webm".to_string());
    let clean_mime = raw_mime.split(';').next().unwrap_or("audio/webm").trim().to_string();
    let codec = if clean_mime.contains("webm") || raw_mime.contains("opus") {
        AudioCodec::Opus
    } else if clean_mime.contains("mp4") {
        AudioCodec::Aac
    } else {
        AudioCodec::Unknown
    };
    Some(StreamInfo {
        video_id: video_id.to_string(),
        expires_at_unix: extract_expire_unix(&stream_url),
        url: stream_url,
        user_agent: WEB_REMIX_UA.to_string(),
        mime_type: clean_mime,
        codec,
        bitrate: 128_000,
        sample_rate_hz: 48_000,
        content_length: None,
        loudness_db: None,
        client_used: "UNHEARD_EDGE".to_string(),
        playability_status: "OK".to_string(),
    })
}

#[uniffi::export]
pub fn resolve_audio_stream_excluding(
    video_id: String,
    cookie: Option<String>,
    excluded_clients: Vec<String>,
) -> Result<StreamInfo, CoreError> {
    let vid = video_id.trim();
    if vid.len() != 11 {
        return Err(CoreError::InvalidInput {
            reason: "YouTube video_id must be 11 characters".to_string(),
        });
    }

    let client = build_http_client(14)?;
    let mut last_playability = String::from("UNPLAYABLE");

    for profile in mobile_player_profiles() {
        if excluded_clients
            .iter()
            .any(|ex| ex.eq_ignore_ascii_case(profile.name))
        {
            continue;
        }

        // Skip ANDROID_MUSIC when user has no cookie (saves a guaranteed LOGIN_REQUIRED roundtrip)
        let clean_cookie = cookie.as_deref().map(str::trim).filter(|c| !c.is_empty());
        if profile.name == "ANDROID_MUSIC" && clean_cookie.is_none() {
            continue;
        }

        let url = format!("{}/player?prettyPrint=false", profile.endpoint_base);
        let body = json!({
            "context": profile.context_json,
            "videoId": vid,
            "contentCheckOk": true,
            "racyCheckOk": true
        });

        let mut req = client
            .post(&url)
            .header("User-Agent", profile.user_agent)
            .header("X-Youtube-Client-Name", profile.client_id_header)
            .header("X-Youtube-Client-Version", profile.client_version)
            .header("Content-Type", "application/json");

        if let Some(orig) = profile.origin_header {
            req = req
                .header("Origin", orig)
                .header("Referer", format!("{}/", orig));
        }

        if profile.send_cookie {
            if let Some(raw_cookie) = clean_cookie {
                req = req
                    .header("Cookie", raw_cookie)
                    .header("X-Goog-AuthUser", "0");
                if profile.origin_header == Some(YTM_ORIGIN) {
                    req = req.header("X-Origin", YTM_ORIGIN);
                    if let Some(auth) = compute_sapisidhash_header(raw_cookie, unix_now()) {
                        req = req.header("Authorization", auth);
                    }
                }
            }
        }

        match req.json(&body).send() {
            Ok(resp) if resp.status().is_success() => {
                if let Ok(player_json) = resp.json::<Value>() {
                    match select_best_audio_stream_from_player_json(
                        vid,
                        &player_json,
                        profile.user_agent,
                        profile.name,
                    ) {
                        Ok(stream) => return Ok(stream),
                        Err(playability) => {
                            if last_playability == "UNPLAYABLE" || !playability.contains("UNKNOWN") {
                                last_playability = format!("[{}] {}", profile.name, playability);
                            }
                        }
                    }
                }
            }
            Ok(resp) => {
                if last_playability == "UNPLAYABLE" {
                    last_playability = format!("[{}] HTTP {}", profile.name, resp.status().as_u16());
                }
            }
            Err(e) => {
                if last_playability == "UNPLAYABLE" {
                    last_playability = format!("NETWORK: {}", e);
                }
            }
        }
    }

    if !excluded_clients
        .iter()
        .any(|ex| ex.eq_ignore_ascii_case("UNHEARD_EDGE"))
    {
        if let Some(fallback_stream) = resolve_via_unheard_worker(&client, vid) {
            return Ok(fallback_stream);
        }
    }

    Err(CoreError::NotFound {
        reason: last_playability,
    })
}

#[uniffi::export]
pub fn resolve_audio_stream(
    video_id: String,
    cookie: Option<String>,
) -> Result<StreamInfo, CoreError> {
    resolve_audio_stream_excluding(video_id, cookie, Vec::new())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn computes_deterministic_sapisidhash() {
        let cookie = "VISITOR_INFO1_LIVE=xyz; SAPISID=AbCdEf123456/7890; __Secure-3PAPISID=Sec3PVal";
        let header = compute_sapisidhash_header(cookie, 1_700_000_000).unwrap();
        assert!(header.starts_with("SAPISIDHASH 1700000000_"));
        assert!(header.contains("SAPISID3PHASH 1700000000_"));
        // Verify deterministic SHA-1 length (40 hex chars)
        let first_token = header.split_whitespace().nth(1).unwrap();
        let hash_part = first_token.split('_').nth(1).unwrap();
        assert_eq!(hash_part.len(), 40);
    }

    #[test]
    fn parses_durations_and_selects_best_opus_stream() {
        assert_eq!(parse_duration_text("3:45"), Some(225));
        assert_eq!(parse_duration_text("1:02:05"), Some(3725));
        assert_eq!(format_duration_seconds(225), "3:45");

        let player_payload = json!({
            "playabilityStatus": { "status": "OK" },
            "playerConfig": { "audioConfig": { "loudnessDb": -2.5 } },
            "streamingData": {
                "adaptiveFormats": [
                    {
                        "itag": 140,
                        "url": "https://rr1---sn.googlevideo.com/videoplayback?expire=1899999999&itag=140",
                        "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                        "bitrate": 130000,
                        "audioSampleRate": "44100",
                        "contentLength": "3450000"
                    },
                    {
                        "itag": 251,
                        "url": "https://rr1---sn.googlevideo.com/videoplayback?expire=1899999999&itag=251",
                        "mimeType": "audio/webm; codecs=\"opus\"",
                        "bitrate": 162000,
                        "audioSampleRate": "48000",
                        "contentLength": "4120000"
                    }
                ]
            }
        });

        let stream = select_best_audio_stream_from_player_json(
            "dQw4w9WgXcQ",
            &player_payload,
            "TestAgent/1.0",
            "ANDROID_VR",
        )
        .expect("should pick opus stream");

        assert_eq!(stream.codec, AudioCodec::Opus);
        assert_eq!(stream.mime_type, "audio/webm");
        assert_eq!(stream.bitrate, 162_000);
        assert_eq!(stream.expires_at_unix, 1_899_999_999);
        assert_eq!(stream.content_length, Some(4_120_000));
        assert_eq!(stream.user_agent, "TestAgent/1.0");
        assert_eq!(stream.client_used, "ANDROID_VR");
        assert_eq!(stream.playability_status, "OK");
    }

    #[test]
    fn live_resolves_public_video_and_verifies_http_206_audio_bytes() {
        // Integration diagnostic against a real public YouTube Music track ("7wtfhZwyrcc").
        // Note: GitHub Actions runs on Microsoft Azure datacenter IPs where YouTube blocks
        // unauthenticated requests with LOGIN_REQUIRED ("Sign in to confirm you're not a bot").
        let is_ci_datacenter = std::env::var("GITHUB_ACTIONS").is_ok();
        let resolved = match resolve_audio_stream("7wtfhZwyrcc".to_string(), None) {
            Ok(s) => s,
            Err(CoreError::Network { .. }) => return,
            Err(CoreError::NotFound { ref reason }) if is_ci_datacenter => {
                eprintln!("Skipping live googlevideo probe on CI datacenter IP: {}", reason);
                return;
            }
            Err(other) => panic!("Live resolve_audio_stream failed: {:?}", other),
        };

        assert!(!resolved.url.is_empty());
        assert!(resolved.mime_type == "audio/webm" || resolved.mime_type == "audio/mp4");
        assert!(resolved.bitrate > 0);
        assert!(!resolved.client_used.is_empty());
        assert_eq!(resolved.playability_status, "OK");

        // Probe the exact googlevideo URL with Range + exact matching User-Agent
        let http = build_http_client(12).unwrap();
        let probe = http
            .get(&resolved.url)
            .header("User-Agent", &resolved.user_agent)
            .header("Range", "bytes=0-2047")
            .send()
            .expect("stream byte-range probe should succeed");

        let code = probe.status().as_u16();
        assert!(
            code == 200 || code == 206,
            "Expected HTTP 200/206 from googlevideo using client {}, got HTTP {}",
            resolved.client_used,
            code
        );
        let bytes = probe.bytes().expect("read audio probe bytes");
        assert!(bytes.len() >= 1024, "Expected >=1024 audio bytes, got {}", bytes.len());
    }

    #[test]
    fn parses_home_feed_suggestions_and_up_next_payloads() {
        let home_json = json!({
            "contents": {
                "singleColumnBrowseResultsRenderer": {
                    "tabs": [{
                        "tabRenderer": {
                            "content": {
                                "sectionListRenderer": {
                                    "contents": [{
                                        "musicCarouselShelfRenderer": {
                                            "header": {
                                                "musicCarouselShelfBasicHeaderRenderer": {
                                                    "title": { "runs": [{ "text": "Selecciones rápidas" }] }
                                                }
                                            },
                                            "contents": [{
                                                "musicResponsiveListItemRenderer": {
                                                    "playlistItemData": { "videoId": "abc12345678" },
                                                    "flexColumns": [
                                                        {
                                                            "musicResponsiveListItemFlexColumnRenderer": {
                                                                "text": { "runs": [{ "text": "Canción Uno" }] }
                                                            }
                                                        },
                                                        {
                                                            "musicResponsiveListItemFlexColumnRenderer": {
                                                                "text": { "runs": [{ "text": "Artista X" }, { "text": " • " }, { "text": "3:12" }] }
                                                            }
                                                        }
                                                    ]
                                                }
                                            }]
                                        }
                                    }]
                                }
                            }
                        }
                    }]
                }
            }
        });

        let feed = parse_home_feed_json(&home_json);
        assert_eq!(feed.sections.len(), 1);
        assert_eq!(feed.sections[0].title, "Selecciones rápidas");
        assert_eq!(feed.sections[0].tracks[0].video_id, "abc12345678");
        assert_eq!(feed.sections[0].tracks[0].artist, "Artista X");
        assert_eq!(feed.sections[0].tracks[0].duration_seconds, 192);

        let sug_json = json!({
            "contents": [{
                "searchSuggestionsSectionRenderer": {
                    "contents": [{
                        "searchSuggestionRenderer": {
                            "navigationEndpoint": { "searchEndpoint": { "query": "daft punk" } }
                        }
                    }]
                }
            }]
        });
        assert_eq!(parse_suggestions_json(&sug_json), vec!["daft punk"]);

        let next_json = json!({
            "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                    "tabbedRenderer": {
                        "watchNextTabbedResultsRenderer": {
                            "tabs": [{
                                "tabRenderer": {
                                    "content": {
                                        "musicQueueRenderer": {
                                            "content": {
                                                "playlistPanelRenderer": {
                                                    "contents": [{
                                                        "playlistPanelVideoRenderer": {
                                                            "videoId": "xyz98765432",
                                                            "title": { "runs": [{ "text": "Siguiente Pista" }] },
                                                            "longBylineText": { "runs": [{ "text": "Banda Y • Álbum Z" }] },
                                                            "lengthText": { "runs": [{ "text": "4:05" }] }
                                                        }
                                                    }]
                                                }
                                            }
                                        }
                                    }
                                }
                            }]
                        }
                    }
                }
            }
        });
        let queue = parse_up_next_json(&next_json);
        assert_eq!(queue.len(), 1);
        assert_eq!(queue[0].video_id, "xyz98765432");
        assert_eq!(queue[0].artist, "Banda Y");
        assert_eq!(queue[0].album.as_deref(), Some("Álbum Z"));
        assert_eq!(queue[0].duration_seconds, 245);
    }
}
