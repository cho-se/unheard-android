use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha1::{Digest, Sha1};
use std::collections::{HashMap, VecDeque};
use std::sync::{Mutex, OnceLock, RwLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use crate::{shared_http_client, CoreError};

const YTM_BASE: &str = "https://music.youtube.com/youtubei/v1";
const YT_BASE: &str = "https://www.youtube.com/youtubei/v1";
const YTM_ORIGIN: &str = "https://music.youtube.com";
const YT_ORIGIN: &str = "https://www.youtube.com";
const WEB_REMIX_VERSION: &str = "1.20250312.01.00";
const WEB_REMIX_UA: &str =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

const STREAM_CACHE_TTL_SECS: u64 = 4 * 3600; // 4 hours RAM TTL
const STREAM_CACHE_MAX_ENTRIES: usize = 200;

static DURATION_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"^(?:(\d{1,2}):)?(\d{1,2}):(\d{2})$").unwrap());
static EXPIRE_PARAM_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?:[?&]expire=|/expire/)(\d{9,12})").unwrap());
static GOOGLE_THUMB_SIZE_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"=w\d+-h\d+[^/]*$").unwrap());
static SW_VISITOR_DATA_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#""(Cgt[A-Za-z0-9_\-%]{12,})""#).unwrap());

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

/// One shelf of an artist page. `more_*` open the full list when the shelf only shows its start.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct ArtistShelf {
    pub title: String,
    pub tracks: Vec<Track>,
    pub collections: Vec<MediaCollectionItem>,
    pub more_browse_id: Option<String>,
    pub more_params: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct ArtistPage {
    pub browse_id: String,
    pub name: String,
    pub description: Option<String>,
    pub subscribers: Option<String>,
    pub monthly_listeners: Option<String>,
    pub thumbnails: Vec<Thumbnail>,
    pub top_songs: Vec<Track>,
    pub top_songs_browse_id: Option<String>,
    pub shelves: Vec<ArtistShelf>,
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
    pub is_hls: bool,
}

fn unix_now() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(1_735_000_000)
}

/// Sanitizes and deduplicates a `Cookie` header string (`key=value; key2=value2`),
/// stripping newlines, control chars, broken quotes, and empty pairs so HTTP/2 GFE never rejects with 400.
pub fn sanitize_cookie_header(raw: &str) -> String {
    let mut order: Vec<String> = Vec::new();
    let mut values: HashMap<String, String> = HashMap::new();

    for segment in raw.split(';') {
        let cleaned_seg: String = segment
            .chars()
            .filter(|&c| c >= ' ' && c != '\u{007f}')
            .collect();
        let trimmed = cleaned_seg.trim();
        let Some(eq_idx) = trimmed.find('=') else {
            continue;
        };
        if eq_idx == 0 {
            continue;
        }
        let key = trimmed[..eq_idx].trim();
        let mut val = trimmed[eq_idx + 1..].trim();

        // Strip broken/unbalanced leading or trailing quotes
        if (val.starts_with('"') && !val.ends_with('"'))
            || (!val.starts_with('"') && val.ends_with('"'))
        {
            val = val.trim_matches('"').trim();
        }
        if key.is_empty()
            || val.is_empty()
            || key.chars().any(|c| c.is_whitespace() || c == '"' || c == ',')
        {
            continue;
        }
        if !values.contains_key(key) {
            order.push(key.to_string());
        }
        values.insert(key.to_string(), val.to_string());
    }

    order
        .into_iter()
        .filter_map(|k| values.remove(&k).map(|v| format!("{}={}", k, v)))
        .collect::<Vec<_>>()
        .join("; ")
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

/// Computes YouTube's SAPISIDHASH authorization header locally for a specific origin
/// (`https://music.youtube.com` for WEB_REMIX, `https://www.youtube.com` for TVHTML5).
pub fn compute_sapisidhash_header_for_origin(
    cookie_str: &str,
    timestamp: u64,
    origin: &str,
) -> Option<String> {
    let sapisid = extract_cookie_value(cookie_str, "SAPISID")
        .or_else(|| extract_cookie_value(cookie_str, "__Secure-3PAPISID"))
        .or_else(|| extract_cookie_value(cookie_str, "__Secure-1PAPISID"))?;

    let main_hash = sha1_hex(&format!("{} {} {}", timestamp, sapisid, origin));
    let mut parts = vec![format!("SAPISIDHASH {}_{}", timestamp, main_hash)];

    if let Some(p1) = extract_cookie_value(cookie_str, "__Secure-1PAPISID") {
        let h1 = sha1_hex(&format!("{} {} {}", timestamp, p1, origin));
        parts.push(format!("SAPISID1PHASH {}_{}", timestamp, h1));
    }
    if let Some(p3) = extract_cookie_value(cookie_str, "__Secure-3PAPISID") {
        let h3 = sha1_hex(&format!("{} {} {}", timestamp, p3, origin));
        parts.push(format!("SAPISID3PHASH {}_{}", timestamp, h3));
    }

    Some(parts.join(" "))
}

/// Computes YouTube Music's SAPISIDHASH authorization header locally from the user's encrypted cookie.
pub fn compute_sapisidhash_header(cookie_str: &str, timestamp: u64) -> Option<String> {
    compute_sapisidhash_header_for_origin(cookie_str, timestamp, YTM_ORIGIN)
}

// ============================================================================
// Persistent Host-Separated In-Memory visitorData Caches
// (CRITICAL: Never send authenticated music.youtube.com visitorData to cookie-less www.youtube.com)
// ============================================================================

static CACHED_YT_VISITOR_DATA: OnceLock<RwLock<Option<String>>> = OnceLock::new();
static CACHED_YTM_VISITOR_DATA: OnceLock<RwLock<Option<String>>> = OnceLock::new();

fn yt_visitor_slot() -> &'static RwLock<Option<String>> {
    CACHED_YT_VISITOR_DATA.get_or_init(|| RwLock::new(None))
}

fn ytm_visitor_slot() -> &'static RwLock<Option<String>> {
    CACHED_YTM_VISITOR_DATA.get_or_init(|| RwLock::new(None))
}

fn read_cached_yt_visitor_data() -> Option<String> {
    yt_visitor_slot().read().ok().and_then(|g| g.clone())
}

pub(crate) fn read_cached_ytm_visitor_data() -> Option<String> {
    ytm_visitor_slot().read().ok().and_then(|g| g.clone())
}

fn store_yt_visitor_data(visitor_data: &str) {
    let trimmed = visitor_data.trim();
    if !trimmed.is_empty() {
        if let Ok(mut guard) = yt_visitor_slot().write() {
            *guard = Some(trimmed.to_string());
        }
    }
}

fn store_ytm_visitor_data(visitor_data: &str) {
    let trimmed = visitor_data.trim();
    if !trimmed.is_empty() {
        if let Ok(mut guard) = ytm_visitor_slot().write() {
            *guard = Some(trimmed.to_string());
        }
    }
}

fn extract_visitor_data_str(json_val: &Value) -> Option<String> {
    json_val
        .pointer("/responseContext/visitorData")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string)
}

/// Fetches or returns clean anonymous `visitorData` strictly from `https://www.youtube.com`.
fn get_or_fetch_yt_visitor_data(client: &reqwest::blocking::Client) -> Option<String> {
    if let Some(existing) = read_cached_yt_visitor_data() {
        return Some(existing);
    }

    // Primary: lightweight /youtubei/v1/visitor_id on www.youtube.com
    let visitor_url = format!("{}/visitor_id?prettyPrint=false", YT_BASE);
    let visitor_body = json!({
        "context": {
            "client": {
                "clientName": "ANDROID_VR",
                "clientVersion": "1.61.48",
                "deviceMake": "Oculus",
                "deviceModel": "Quest 3",
                "osName": "Android",
                "osVersion": "12L",
                "androidSdkVersion": 32,
                "hl": "en",
                "gl": "US"
            }
        }
    });

    if let Ok(resp) = client
        .post(&visitor_url)
        .header(
            "User-Agent",
            "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        )
        .header("X-YouTube-Client-Name", "28")
        .header("X-YouTube-Client-Version", "1.61.48")
        .header("Content-Type", "application/json")
        .json(&visitor_body)
        .send()
    {
        if resp.status().is_success() {
            if let Ok(val) = resp.json::<Value>() {
                if let Some(vd) = extract_visitor_data_str(&val) {
                    store_yt_visitor_data(&vd);
                    return Some(vd);
                }
            }
        }
    }

    // Secondary fallback: www.youtube.com/sw.js_data bootstrap payload
    if let Ok(resp) = client
        .get("https://www.youtube.com/sw.js_data")
        .header("User-Agent", WEB_REMIX_UA)
        .send()
    {
        if resp.status().is_success() {
            if let Ok(text) = resp.text() {
                if let Some(vd) = SW_VISITOR_DATA_RE
                    .captures(&text)
                    .and_then(|c| c.get(1))
                    .map(|m| m.as_str().to_string())
                {
                    store_yt_visitor_data(&vd);
                    return Some(vd);
                }
            }
        }
    }

    None
}

/// Fetches or returns `visitorData` for `https://music.youtube.com`.
fn get_or_fetch_ytm_visitor_data(
    client: &reqwest::blocking::Client,
    cookie: Option<&str>,
) -> Option<String> {
    if let Some(existing) = read_cached_ytm_visitor_data() {
        return Some(existing);
    }
    if let Some(raw_cookie) = cookie {
        if let Some(vc) = extract_cookie_value(raw_cookie, "VISITOR_INFO1_LIVE") {
            return Some(vc);
        }
    }
    let visitor_url = format!("{}/visitor_id?prettyPrint=false", YTM_BASE);
    let visitor_body = json!({
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": WEB_REMIX_VERSION,
                "hl": "en",
                "gl": "US"
            }
        }
    });
    if let Ok(resp) = client
        .post(&visitor_url)
        .header("User-Agent", WEB_REMIX_UA)
        .header("Origin", YTM_ORIGIN)
        .header("X-Origin", YTM_ORIGIN)
        .header("Referer", "https://music.youtube.com/")
        .header("X-YouTube-Client-Name", "67")
        .header("X-YouTube-Client-Version", WEB_REMIX_VERSION)
        .header("Content-Type", "application/json")
        .json(&visitor_body)
        .send()
    {
        if resp.status().is_success() {
            if let Ok(val) = resp.json::<Value>() {
                if let Some(vd) = extract_visitor_data_str(&val) {
                    store_ytm_visitor_data(&vd);
                    return Some(vd);
                }
            }
        }
    }
    None
}

pub(crate) fn web_remix_context(lang: &str) -> Value {
    let hl = if lang.trim().is_empty() { "es" } else { lang.trim() };
    let mut client_obj = json!({
        "clientName": "WEB_REMIX",
        "clientVersion": WEB_REMIX_VERSION,
        "hl": hl,
        "gl": "US",
        "platform": "MOBILE"
    });
    if let Some(vd) = read_cached_ytm_visitor_data() {
        if let Some(map) = client_obj.as_object_mut() {
            map.insert("visitorData".to_string(), Value::String(vd));
        }
    }
    json!({
        "client": client_obj,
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
    let client = shared_http_client()?;
    let url = format!("{}/{}?prettyPrint=false", base_url.trim_end_matches('/'), endpoint);

    let mut req = client
        .post(&url)
        .timeout(Duration::from_secs(12))
        .header("User-Agent", WEB_REMIX_UA)
        .header("Origin", YTM_ORIGIN)
        .header("Referer", "https://music.youtube.com/")
        .header("X-Origin", YTM_ORIGIN)
        .header("X-Youtube-Client-Name", "67")
        .header("X-Youtube-Client-Version", WEB_REMIX_VERSION)
        .header("Content-Type", "application/json");

    let mut visitor_header_sent = false;
    let sanitized_cookie = cookie
        .map(sanitize_cookie_header)
        .filter(|c| !c.is_empty());
    if let Some(ref raw_cookie) = sanitized_cookie {
        req = req
            .header("Cookie", raw_cookie.as_str())
            .header("X-Goog-AuthUser", "0");
        if let Some(auth) = compute_sapisidhash_header(raw_cookie, unix_now()) {
            req = req.header("Authorization", auth);
        }
        if let Some(visitor) = read_cached_ytm_visitor_data()
            .or_else(|| extract_cookie_value(raw_cookie, "VISITOR_INFO1_LIVE"))
        {
            req = req.header("X-Goog-Visitor-Id", visitor);
            visitor_header_sent = true;
        }
    }
    if !visitor_header_sent {
        if let Some(vd) = read_cached_ytm_visitor_data() {
            req = req.header("X-Goog-Visitor-Id", vd);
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

    let parsed: Value = serde_json::from_str(&text).map_err(|e| CoreError::Parse {
        reason: format!("Invalid InnerTube JSON: {}", e),
    })?;
    // Capture visitorData strictly into YTM host slot
    if let Some(vd) = extract_visitor_data_str(&parsed) {
        store_ytm_visitor_data(&vd);
    }
    Ok(parsed)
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

/// "Go to artist" or "Go to album" entry of an item's menu, for items whose text carries no link.
fn menu_browse_id(item: &Value, wanted: MediaItemKind) -> Option<String> {
    item.pointer("/menu/menuRenderer/items")
        .and_then(Value::as_array)?
        .iter()
        .filter_map(|entry| entry.pointer("/menuNavigationItemRenderer/navigationEndpoint/browseEndpoint"))
        .find_map(|browse| {
            let id = browse.get("browseId").and_then(Value::as_str)?;
            let page = browse
                .pointer("/browseEndpointContextSupportedConfigs/browseEndpointContextMusicConfig/pageType")
                .and_then(Value::as_str)?;
            (page.contains(if wanted == MediaItemKind::Artist { "ARTIST" } else { "ALBUM" })).then(|| id.to_string())
        })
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
            artist_id: artist_id.or_else(|| menu_browse_id(item, MediaItemKind::Artist)),
            album,
            album_id: album_id.or_else(|| menu_browse_id(item, MediaItemKind::Album)),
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
            artist_id: menu_browse_id(item, MediaItemKind::Artist),
            album: None,
            album_id: menu_browse_id(item, MediaItemKind::Album),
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

/// Next page of the home feed. `token` is the `continuation_token` of the page before it.
#[uniffi::export]
pub fn get_home_feed_page(
    token: String,
    cookie: Option<String>,
    lang: String,
) -> Result<HomeFeed, CoreError> {
    let body = json!({
        "context": web_remix_context(&lang),
        "continuation": token
    });
    let json_val = post_ytm_json(YTM_BASE, "browse", &body, cookie.as_deref())?;
    Ok(parse_home_feed_json(&json_val))
}

/// Shelves of a browse page that is not the home feed, such as `FEmusic_explore` or `FEmusic_charts`.
#[uniffi::export]
pub fn get_browse_shelves(
    browse_id: String,
    cookie: Option<String>,
    lang: String,
) -> Result<HomeFeed, CoreError> {
    let body = json!({
        "context": web_remix_context(&lang),
        "browseId": browse_id
    });
    let json_val = post_ytm_json(YTM_BASE, "browse", &body, cookie.as_deref())?;
    Ok(parse_home_feed_json(&json_val))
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
        SearchFilter::Playlists => Some("EgWKAQIoAWoKEAkQBRAKEAMQBA%3D%3D"),
    }
}

/// Podcasts, episodes and personal profiles show up in unfiltered results and are not music.
fn is_non_music_result(item: &Value) -> bool {
    const KINDS: [&str; 7] = [
        "episodio", "episode", "pódcast", "podcast", "perfil", "profile", "audiolibro",
    ];
    item.pointer("/flexColumns/1/musicResponsiveListItemFlexColumnRenderer/text/runs/0")
        .filter(|run| run.get("navigationEndpoint").is_none())
        .and_then(|run| run.get("text").and_then(Value::as_str))
        .map(|kind| KINDS.contains(&kind.trim().to_lowercase().as_str()))
        .unwrap_or(false)
}

/// The highlighted first result: an artist, an album or a song, sometimes with a few songs of its own.
fn parse_top_result_card(card: &Value, tracks: &mut Vec<Track>, collections: &mut Vec<MediaCollectionItem>) {
    let title = card.get("title").map(runs_text).unwrap_or_default();
    let subtitle = card.get("subtitle").map(runs_text).unwrap_or_default();
    let endpoint = card.pointer("/title/runs/0/navigationEndpoint").or_else(|| card.get("onTap"));
    let mut artist: Option<(String, String)> = None;

    if let Some(node) = endpoint.filter(|_| !title.is_empty()) {
        if let Some(browse) = node.get("browseEndpoint") {
            if let Some(id) = browse.get("browseId").and_then(Value::as_str) {
                let page = browse
                    .pointer("/browseEndpointContextSupportedConfigs/browseEndpointContextMusicConfig/pageType")
                    .and_then(Value::as_str);
                let kind = classify_browse_kind(id, page);
                if kind == MediaItemKind::Artist {
                    artist = Some((title.clone(), id.to_string()));
                }
                collections.push(MediaCollectionItem {
                    browse_id: id.to_string(),
                    playlist_id: None,
                    kind,
                    title,
                    subtitle,
                    thumbnails: extract_thumbnails(card),
                });
            }
        } else if let Some(id) = node.pointer("/watchEndpoint/videoId").and_then(Value::as_str) {
            let empty = Vec::new();
            let runs = card.pointer("/subtitle/runs").and_then(Value::as_array).unwrap_or(&empty);
            let linked = |wanted: MediaItemKind| {
                runs.iter().find_map(|r| {
                    let b = r.pointer("/navigationEndpoint/browseEndpoint/browseId").and_then(Value::as_str)?;
                    let text = r.get("text").and_then(Value::as_str)?.trim().to_string();
                    (classify_browse_kind(b, None) == wanted).then(|| (text, b.to_string()))
                })
            };
            let by = linked(MediaItemKind::Artist);
            let album = linked(MediaItemKind::Album);
            let duration = runs
                .iter()
                .filter_map(|r| r.get("text").and_then(Value::as_str))
                .find(|t| parse_duration_text(t.trim()).is_some())
                .unwrap_or("")
                .trim()
                .to_string();
            tracks.push(Track {
                video_id: id.to_string(),
                title,
                artist: by.as_ref().map(|a| a.0.clone()).unwrap_or_else(|| "YouTube Music".to_string()),
                artist_id: by.map(|a| a.1),
                album: album.as_ref().map(|a| a.0.clone()),
                album_id: album.map(|a| a.1),
                duration_seconds: parse_duration_text(&duration).unwrap_or(0),
                duration_text: duration,
                thumbnails: extract_thumbnails(card),
                is_explicit: has_explicit_badge(card),
            });
        }
    }

    for entry in card.get("contents").and_then(Value::as_array).into_iter().flatten() {
        let Some(item) = entry.get("musicResponsiveListItemRenderer") else { continue };
        if is_non_music_result(item) {
            continue;
        }
        match parse_responsive_list_item(item, None, None, &[]) {
            Some(ParsedMediaNode::TrackItem(mut t)) => {
                // Songs under an artist card leave the artist out.
                if let Some((name, id)) = &artist {
                    if t.artist_id.as_ref().map_or(true, |own| own == id) {
                        t.artist = name.clone();
                        t.artist_id = Some(id.clone());
                    }
                }
                tracks.push(t);
            }
            Some(ParsedMediaNode::CollectionItem(c)) => collections.push(c),
            None => {}
        }
    }
}

/// Search results in page order without repeats. Filtered pages put them in shelves, while the
/// unfiltered one sends every result loose inside its own `itemSectionRenderer`, below a card.
pub fn parse_search_json(root: &Value) -> (Vec<Track>, Vec<MediaCollectionItem>) {
    fn walk(v: &Value, tracks: &mut Vec<Track>, collections: &mut Vec<MediaCollectionItem>) {
        match v {
            Value::Object(map) => {
                if let Some(card) = map.get("musicCardShelfRenderer") {
                    parse_top_result_card(card, tracks, collections);
                    return;
                }
                let node = if let Some(item) = map.get("musicResponsiveListItemRenderer") {
                    if is_non_music_result(item) {
                        return;
                    }
                    parse_responsive_list_item(item, None, None, &[])
                } else if let Some(item) = map.get("musicTwoRowItemRenderer") {
                    parse_two_row_item(item)
                } else {
                    map.values().for_each(|val| walk(val, tracks, collections));
                    return;
                };
                match node {
                    Some(ParsedMediaNode::TrackItem(t)) => tracks.push(t),
                    Some(ParsedMediaNode::CollectionItem(c)) => collections.push(c),
                    None => {}
                }
            }
            Value::Array(arr) => arr.iter().for_each(|val| walk(val, tracks, collections)),
            _ => {}
        }
    }
    let mut tracks = Vec::new();
    let mut collections = Vec::new();
    walk(root, &mut tracks, &mut collections);
    let mut seen = std::collections::HashSet::new();
    tracks.retain(|t| seen.insert(t.video_id.clone()));
    collections.retain(|c| seen.insert(c.browse_id.clone()));
    (tracks, collections)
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
    let (tracks, collections) = parse_search_json(&json_val);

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

/// Artist page with its shelves kept apart, unlike `get_browse_details`, which flattens them.
pub fn parse_artist_page_json(browse_id: &str, root: &Value) -> ArtistPage {
    let (name, _, description, thumbnails) = find_header_metadata(root);
    let header = root.pointer("/header/musicImmersiveHeaderRenderer");
    let text_at = |path: &str| {
        header
            .and_then(|h| h.pointer(path))
            .map(runs_text)
            .filter(|t| !t.is_empty())
    };

    let mut page = ArtistPage {
        browse_id: browse_id.to_string(),
        description,
        subscribers: text_at("/subscriptionButton/subscribeButtonRenderer/subscriberCountText"),
        monthly_listeners: text_at("/monthlyListenerCount"),
        thumbnails,
        top_songs: Vec::new(),
        top_songs_browse_id: None,
        shelves: Vec::new(),
        name,
    };

    let contents = root
        .pointer("/contents/singleColumnBrowseResultsRenderer/tabs/0/tabRenderer/content/sectionListRenderer/contents")
        .and_then(Value::as_array);
    for entry in contents.into_iter().flatten() {
        let (shelf, is_song_list) = match (entry.get("musicShelfRenderer"), entry.get("musicCarouselShelfRenderer")) {
            (Some(s), _) => (s, true),
            (_, Some(s)) => (s, false),
            _ => continue,
        };
        let mut found = Vec::new();
        collect_shelves_from_value(entry, &mut found, Some(page.name.as_str()), None, &page.thumbnails);
        let Some(section) = found.into_iter().next() else { continue };
        let more = shelf
            .pointer("/title/runs/0/navigationEndpoint/browseEndpoint")
            .or_else(|| {
                shelf.pointer("/header/musicCarouselShelfBasicHeaderRenderer/title/runs/0/navigationEndpoint/browseEndpoint")
            })
            .or_else(|| shelf.pointer("/bottomEndpoint/browseEndpoint"));
        let field = |key: &str| more.and_then(|m| m.get(key)).and_then(Value::as_str).map(str::to_string);

        if is_song_list && page.top_songs.is_empty() && !section.tracks.is_empty() {
            page.top_songs = section.tracks;
            page.top_songs_browse_id = field("browseId");
        } else {
            page.shelves.push(ArtistShelf {
                title: section.title,
                tracks: section.tracks,
                collections: section.collections,
                more_browse_id: field("browseId"),
                more_params: field("params"),
            });
        }
    }
    page
}

#[uniffi::export]
pub fn get_artist_page(
    browse_id: String,
    cookie: Option<String>,
    lang: String,
) -> Result<ArtistPage, CoreError> {
    let id = browse_id.trim();
    if id.is_empty() {
        return Err(CoreError::InvalidInput {
            reason: "browse_id cannot be empty".to_string(),
        });
    }
    let body = json!({ "context": web_remix_context(&lang), "browseId": id });
    let json_val = post_ytm_json(YTM_BASE, "browse", &body, cookie.as_deref())?;
    let page = parse_artist_page_json(id, &json_val);
    if page.name.is_empty() {
        return Err(CoreError::Parse {
            reason: "Artist page without a name".to_string(),
        });
    }
    Ok(page)
}

/// Full list behind the "more" button of an artist shelf.
#[uniffi::export]
pub fn get_artist_shelf(
    browse_id: String,
    params: Option<String>,
    cookie: Option<String>,
    lang: String,
) -> Result<HomeFeed, CoreError> {
    let mut body = json!({ "context": web_remix_context(&lang), "browseId": browse_id });
    if let Some(p) = params {
        body["params"] = Value::String(p);
    }
    let json_val = post_ytm_json(YTM_BASE, "browse", &body, cookie.as_deref())?;
    Ok(parse_home_feed_json(&json_val))
}

// ============================================================================
// 4. Playlists of the signed-in account
// ============================================================================

const MAX_PLAYLIST_PAGES: usize = 30;

struct PlaylistEntry {
    track: Track,
    /// Identifies this occurrence of the song, which is what YouTube Music needs to remove it.
    set_video_id: Option<String>,
}

fn bare_playlist_id(raw: &str) -> String {
    let id = raw.trim();
    id.strip_prefix("VL").unwrap_or(id).to_string()
}

fn required_cookie(cookie: &str) -> Result<&str, CoreError> {
    Some(cookie.trim())
        .filter(|c| !c.is_empty())
        .ok_or_else(|| CoreError::Unauthorized {
            reason: "YouTube Music cookie is required to edit playlists".to_string(),
        })
}

/// Songs of one playlist page and the token of the next one. Suggested songs live in another shelf
/// of the same page, so only the playlist's own shelf is read.
fn parse_playlist_page(root: &Value) -> (Vec<PlaylistEntry>, Option<String>) {
    fn own_items(v: &Value) -> Option<(&Vec<Value>, Option<&Value>)> {
        match v {
            Value::Object(map) => {
                for key in ["musicPlaylistShelfRenderer", "musicPlaylistShelfContinuation"] {
                    if let Some(shelf) = map.get(key) {
                        return Some((shelf.get("contents")?.as_array()?, shelf.get("continuations")));
                    }
                }
                if let Some(more) = map.get("appendContinuationItemsAction") {
                    return Some((more.get("continuationItems")?.as_array()?, None));
                }
                map.values().find_map(own_items)
            }
            Value::Array(arr) => arr.iter().find_map(own_items),
            _ => None,
        }
    }
    let Some((items, continuations)) = own_items(root) else {
        return (Vec::new(), None);
    };
    let mut entries = Vec::new();
    let mut next = continuations.and_then(find_continuation_token);
    for item in items {
        if let Some(row) = item.get("musicResponsiveListItemRenderer") {
            if let Some(ParsedMediaNode::TrackItem(track)) = parse_responsive_list_item(row, None, None, &[]) {
                let set_video_id = row
                    .pointer("/playlistItemData/playlistSetVideoId")
                    .and_then(Value::as_str)
                    .map(str::to_string);
                entries.push(PlaylistEntry { track, set_video_id });
            }
        } else if let Some(more) = item.get("continuationItemRenderer") {
            next = more
                .pointer("/continuationEndpoint/continuationCommand/token")
                .and_then(Value::as_str)
                .or_else(|| {
                    // Newer pages wrap the command together with others.
                    more.pointer("/continuationEndpoint/commandExecutorCommand/commands")
                        .and_then(Value::as_array)
                        .and_then(|all| {
                            all.iter().find_map(|c| c.pointer("/continuationCommand/token").and_then(Value::as_str))
                        })
                })
                .map(str::to_string)
                .or(next);
        }
    }
    (entries, next)
}

/// The whole playlist or an error: a partial list must never pass for the complete one.
fn fetch_playlist(playlist_id: &str, cookie: Option<&str>) -> Result<Vec<PlaylistEntry>, CoreError> {
    let mut body = json!({
        "context": web_remix_context("es"),
        "browseId": format!("VL{}", bare_playlist_id(playlist_id))
    });
    let mut all = Vec::new();
    for _ in 0..MAX_PLAYLIST_PAGES {
        let json_val = post_ytm_json(YTM_BASE, "browse", &body, cookie)?;
        let (entries, next) = parse_playlist_page(&json_val);
        if entries.is_empty() && next.is_some() {
            break;
        }
        all.extend(entries);
        match next {
            Some(token) => body = json!({ "context": web_remix_context("es"), "continuation": token }),
            None => return Ok(all),
        }
    }
    Err(CoreError::Parse {
        reason: "Playlist could not be read to its end".to_string(),
    })
}

/// Every song of a playlist, following its pages.
#[uniffi::export]
pub fn get_playlist_tracks(
    playlist_id: String,
    cookie: Option<String>,
) -> Result<Vec<Track>, CoreError> {
    Ok(fetch_playlist(&playlist_id, cookie.as_deref())?
        .into_iter()
        .map(|e| e.track)
        .collect())
}

/// Creates a private playlist in the user's account and returns its id.
#[uniffi::export]
pub fn create_ytm_playlist(
    title: String,
    video_ids: Vec<String>,
    cookie: String,
) -> Result<String, CoreError> {
    let cookie = required_cookie(&cookie)?;
    let name = title.trim();
    if name.is_empty() {
        return Err(CoreError::InvalidInput {
            reason: "Playlist title cannot be empty".to_string(),
        });
    }
    let body = json!({
        "context": web_remix_context("es"),
        "title": name,
        "privacyStatus": "PRIVATE",
        "videoIds": video_ids
    });
    let json_val = post_ytm_json(YTM_BASE, "playlist/create", &body, Some(cookie))?;
    json_val
        .get("playlistId")
        .and_then(Value::as_str)
        .filter(|id| !id.is_empty())
        .map(bare_playlist_id)
        .ok_or_else(|| CoreError::Parse {
            reason: "YouTube Music did not return the new playlist".to_string(),
        })
}

/// Edits that turn `remote` into the wanted playlist. Songs already there are not added twice.
fn playlist_edit_actions(remote: &[PlaylistEntry], add: &[String], remove: &[String]) -> Vec<Value> {
    let removals = remote
        .iter()
        .filter(|e| remove.contains(&e.track.video_id))
        .filter_map(|e| {
            e.set_video_id.as_ref().map(|set| {
                json!({
                    "action": "ACTION_REMOVE_VIDEO",
                    "removedVideoId": e.track.video_id,
                    "setVideoId": set
                })
            })
        });
    let additions = add
        .iter()
        .filter(|id| !remote.iter().any(|e| &e.track.video_id == *id))
        .map(|id| json!({ "action": "ACTION_ADD_VIDEO", "addedVideoId": id }));
    removals.chain(additions).collect()
}

fn edit_playlist(playlist_id: &str, actions: Vec<Value>, cookie: &str) -> Result<(), CoreError> {
    let body = json!({
        "context": web_remix_context("es"),
        "playlistId": bare_playlist_id(playlist_id),
        "actions": actions
    });
    let json_val = post_ytm_json(YTM_BASE, "browse/edit_playlist", &body, Some(cookie))?;
    match json_val.get("status").and_then(Value::as_str) {
        Some("STATUS_SUCCEEDED") => Ok(()),
        other => Err(CoreError::Api {
            status: 200,
            reason: format!("Playlist edit rejected: {}", other.unwrap_or("no status")),
        }),
    }
}

/// Sends pending changes and returns the songs the playlist had before them, minus the removed ones.
/// The songs in `add` are left for the caller to append, since a read right after a write can be stale.
#[uniffi::export]
pub fn sync_ytm_playlist(
    playlist_id: String,
    add: Vec<String>,
    remove: Vec<String>,
    cookie: String,
) -> Result<Vec<Track>, CoreError> {
    let cookie = required_cookie(&cookie)?;
    let remote = fetch_playlist(&playlist_id, Some(cookie))?;
    let actions = playlist_edit_actions(&remote, &add, &remove);
    if !actions.is_empty() {
        edit_playlist(&playlist_id, actions, cookie)?;
    }
    Ok(remote
        .into_iter()
        .map(|e| e.track)
        .filter(|t| !remove.contains(&t.video_id))
        .collect())
}

#[uniffi::export]
pub fn rename_ytm_playlist(playlist_id: String, title: String, cookie: String) -> Result<(), CoreError> {
    let action = json!({ "action": "ACTION_SET_PLAYLIST_NAME", "playlistName": title.trim() });
    edit_playlist(&playlist_id, vec![action], required_cookie(&cookie)?)
}

#[uniffi::export]
pub fn delete_ytm_playlist(playlist_id: String, cookie: String) -> Result<(), CoreError> {
    let body = json!({
        "context": web_remix_context("es"),
        "playlistId": bare_playlist_id(&playlist_id)
    });
    post_ytm_json(YTM_BASE, "playlist/delete", &body, Some(required_cookie(&cookie)?)).map(|_| ())
}

// ============================================================================
// 5. Up Next / Radio Automix Queue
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
                            let linked = |wanted: MediaItemKind| {
                                pvr.pointer("/longBylineText/runs")
                                    .and_then(Value::as_array)
                                    .into_iter()
                                    .flatten()
                                    .filter_map(|r| {
                                        r.pointer("/navigationEndpoint/browseEndpoint/browseId")
                                            .and_then(Value::as_str)
                                    })
                                    .find(|id| classify_browse_kind(id, None) == wanted)
                                    .map(str::to_string)
                            };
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
                                artist_id: linked(MediaItemKind::Artist),
                                album,
                                album_id: linked(MediaItemKind::Album),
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
// 6. Multi-Client Direct Audio Stream Resolver + 4h RAM Cache + Lookahead
// ============================================================================

#[derive(Debug, Clone)]
struct CachedStreamEntry {
    stream: StreamInfo,
    cached_at_unix: u64,
}

#[derive(Default)]
struct StreamRamCache {
    entries: HashMap<String, CachedStreamEntry>,
    order: VecDeque<String>,
}

impl StreamRamCache {
    fn get_valid(&mut self, video_id: &str, now_unix: u64) -> Option<StreamInfo> {
        let valid = match self.entries.get(video_id) {
            Some(entry) => {
                let within_ttl = now_unix < entry.cached_at_unix.saturating_add(STREAM_CACHE_TTL_SECS);
                let not_expired = entry.stream.expires_at_unix > now_unix.saturating_add(120);
                if within_ttl && not_expired {
                    Some(entry.stream.clone())
                } else {
                    None
                }
            }
            None => return None,
        };

        if valid.is_none() {
            self.remove(video_id);
        }
        valid
    }

    fn insert(&mut self, video_id: String, stream: StreamInfo, now_unix: u64) {
        if self.entries.contains_key(&video_id) {
            self.order.retain(|k| k != &video_id);
        } else if self.entries.len() >= STREAM_CACHE_MAX_ENTRIES {
            while self.entries.len() >= STREAM_CACHE_MAX_ENTRIES {
                if let Some(oldest) = self.order.pop_front() {
                    self.entries.remove(&oldest);
                } else {
                    break;
                }
            }
        }
        self.order.push_back(video_id.clone());
        self.entries.insert(
            video_id,
            CachedStreamEntry {
                stream,
                cached_at_unix: now_unix,
            },
        );
    }

    fn remove(&mut self, video_id: &str) {
        if self.entries.remove(video_id).is_some() {
            self.order.retain(|k| k != video_id);
        }
    }

    fn clear(&mut self) {
        self.entries.clear();
        self.order.clear();
    }
}

static STREAM_RAM_CACHE: OnceLock<Mutex<StreamRamCache>> = OnceLock::new();

fn stream_cache_lock() -> &'static Mutex<StreamRamCache> {
    STREAM_RAM_CACHE.get_or_init(|| Mutex::new(StreamRamCache::default()))
}

fn get_cached_stream(video_id: &str) -> Option<StreamInfo> {
    let now = unix_now();
    stream_cache_lock()
        .lock()
        .ok()
        .and_then(|mut c| c.get_valid(video_id, now))
}

fn put_cached_stream(video_id: &str, stream: &StreamInfo) {
    let now = unix_now();
    if let Ok(mut c) = stream_cache_lock().lock() {
        c.insert(video_id.to_string(), stream.clone(), now);
    }
}

/// Stores an externally resolved direct stream (e.g. Android WebView BotGuard fallback)
/// into the shared 4-hour 200-entry RAM cache for 0 ms instant ExoPlayer playback.
#[uniffi::export]
pub fn cache_external_stream(stream: StreamInfo) {
    let vid = stream.video_id.trim();
    if vid.len() == 11 && !stream.url.trim().is_empty() {
        put_cached_stream(vid, &stream);
    }
}

#[uniffi::export]
pub fn invalidate_cached_stream(video_id: String) {
    let trimmed = video_id.trim();
    if let Ok(mut c) = stream_cache_lock().lock() {
        c.remove(trimmed);
    }
}

#[uniffi::export]
pub fn clear_stream_cache() {
    if let Ok(mut c) = stream_cache_lock().lock() {
        c.clear();
    }
}

struct PlayerClientProfile {
    name: &'static str,
    short_tag: &'static str,
    endpoint_base: &'static str,
    client_id_header: &'static str,
    client_version: &'static str,
    user_agent: &'static str,
    requires_cookie: bool,
    send_cookie: bool,
    prefer_hls_only: bool,
    uses_cipher_solver: bool,
    only_when_excluded: Option<&'static str>,
    origin_header: Option<&'static str>,
    referer_header: Option<&'static str>,
    context_json: Value,
}

const VISIONOS_UA: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";
const IOS_PRODUCER_UA: &str =
    "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";
const IOS_APP_UA: &str =
    "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";
const TV_TIZEN_UA: &str = "Mozilla/5.0 (SMART-TV; LINUX; Tizen 9.0) AppleWebKit/537.36 (KHTML, like Gecko) 120.0.6099.5/9.0 TV Safari/537.36";

/// Ordered InnerTube player fallback chain (v0.1.5 — Aeri-inspired clean-room architecture):
/// 1. `VISIONOS` 1.02 on `www.youtube.com` (NO cookies — direct Opus 251 + AAC 140 + HLS 234, zero cipher, zero PO token)
/// 2. `IOS_PRODUCER` 0.147.945 on `www.youtube.com` (NO cookies — plays Made-for-Kids & tracks VISIONOS refuses)
/// 3. `IOS` 20.10.4 on `www.youtube.com` (NO cookies — direct `adaptiveFormats` OR native HLS `.m3u8`)
/// 4. `VISIONOS_HLS` & `IOS_HLS` (triggered automatically if progressive CDN got 403)
/// 5. `ANDROID_VR` 1.61.48 on `www.youtube.com` (NO cookies)
/// 6. `VISIONOS_AUTH` & `IOS_PRODUCER_AUTH` (WITH cookies + `SAPISIDHASH` for `www.youtube.com` — cipher-free signed-in!)
/// 7. `TVHTML5` 5.20260707 (Samsung Tizen, WITH cookies + `sts` + `yt-dlp/ejs` `signatureCipher` & `n` solver)
/// 8. `WEB_REMIX` on `music.youtube.com` (WITH cookies + `sts` + `yt-dlp/ejs` `signatureCipher` & `n` solver)
fn player_client_profiles() -> Vec<PlayerClientProfile> {
    vec![
        PlayerClientProfile {
            name: "VISIONOS",
            short_tag: "VOS",
            endpoint_base: YT_BASE,
            client_id_header: "101",
            client_version: "1.02",
            user_agent: VISIONOS_UA,
            requires_cookie: false,
            send_cookie: false,
            prefer_hls_only: false,
            uses_cipher_solver: false,
            only_when_excluded: None,
            origin_header: Some(YT_ORIGIN),
            referer_header: Some("https://www.youtube.com/"),
            context_json: json!({
                "client": {
                    "clientName": "VISIONOS",
                    "clientVersion": "1.02",
                    "deviceMake": "Apple",
                    "deviceModel": "RealityDevice17,1",
                    "osName": "visionOS",
                    "osVersion": "26.5.23O471",
                    "userAgent": VISIONOS_UA,
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "IOS_PRODUCER",
            short_tag: "IOSP",
            endpoint_base: YT_BASE,
            client_id_header: "92",
            client_version: "0.147.945",
            user_agent: IOS_PRODUCER_UA,
            requires_cookie: false,
            send_cookie: false,
            prefer_hls_only: false,
            uses_cipher_solver: false,
            only_when_excluded: None,
            origin_header: Some(YT_ORIGIN),
            referer_header: Some("https://www.youtube.com/"),
            context_json: json!({
                "client": {
                    "clientName": "IOS_PRODUCER",
                    "clientVersion": "0.147.945",
                    "deviceMake": "Apple",
                    "deviceModel": "iPhone16,2",
                    "osName": "iPhone",
                    "osVersion": "18.3.2.22D82",
                    "userAgent": IOS_PRODUCER_UA,
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "IOS",
            short_tag: "IOS",
            endpoint_base: YT_BASE,
            client_id_header: "5",
            client_version: "20.10.4",
            user_agent: IOS_APP_UA,
            requires_cookie: false,
            send_cookie: false,
            prefer_hls_only: false,
            uses_cipher_solver: false,
            only_when_excluded: None,
            origin_header: None,
            referer_header: None,
            context_json: json!({
                "client": {
                    "clientName": "IOS",
                    "clientVersion": "20.10.4",
                    "deviceMake": "Apple",
                    "deviceModel": "iPhone16,2",
                    "osName": "iPhone",
                    "osVersion": "18.3.2.22D82",
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "VISIONOS_HLS",
            short_tag: "VOS_HLS",
            endpoint_base: YT_BASE,
            client_id_header: "101",
            client_version: "1.02",
            user_agent: VISIONOS_UA,
            requires_cookie: false,
            send_cookie: false,
            prefer_hls_only: true,
            uses_cipher_solver: false,
            only_when_excluded: Some("VISIONOS"),
            origin_header: Some(YT_ORIGIN),
            referer_header: Some("https://www.youtube.com/"),
            context_json: json!({
                "client": {
                    "clientName": "VISIONOS",
                    "clientVersion": "1.02",
                    "deviceMake": "Apple",
                    "deviceModel": "RealityDevice17,1",
                    "osName": "visionOS",
                    "osVersion": "26.5.23O471",
                    "userAgent": VISIONOS_UA,
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "IOS_HLS",
            short_tag: "IOS_HLS",
            endpoint_base: YT_BASE,
            client_id_header: "5",
            client_version: "20.10.4",
            user_agent: IOS_APP_UA,
            requires_cookie: false,
            send_cookie: false,
            prefer_hls_only: true,
            uses_cipher_solver: false,
            only_when_excluded: Some("IOS"),
            origin_header: None,
            referer_header: None,
            context_json: json!({
                "client": {
                    "clientName": "IOS",
                    "clientVersion": "20.10.4",
                    "deviceMake": "Apple",
                    "deviceModel": "iPhone16,2",
                    "osName": "iPhone",
                    "osVersion": "18.3.2.22D82",
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "ANDROID_VR",
            short_tag: "VR",
            endpoint_base: YT_BASE,
            client_id_header: "28",
            client_version: "1.61.48",
            user_agent: "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            requires_cookie: false,
            send_cookie: false,
            prefer_hls_only: false,
            uses_cipher_solver: false,
            only_when_excluded: None,
            origin_header: None,
            referer_header: None,
            context_json: json!({
                "client": {
                    "clientName": "ANDROID_VR",
                    "clientVersion": "1.61.48",
                    "deviceMake": "Oculus",
                    "deviceModel": "Quest 3",
                    "osName": "Android",
                    "osVersion": "12L",
                    "androidSdkVersion": 32,
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "VISIONOS_AUTH",
            short_tag: "VOS+",
            endpoint_base: YT_BASE,
            client_id_header: "101",
            client_version: "1.02",
            user_agent: VISIONOS_UA,
            requires_cookie: true,
            send_cookie: true,
            prefer_hls_only: false,
            uses_cipher_solver: false,
            only_when_excluded: None,
            origin_header: Some(YT_ORIGIN),
            referer_header: Some("https://www.youtube.com/"),
            context_json: json!({
                "client": {
                    "clientName": "VISIONOS",
                    "clientVersion": "1.02",
                    "deviceMake": "Apple",
                    "deviceModel": "RealityDevice17,1",
                    "osName": "visionOS",
                    "osVersion": "26.5.23O471",
                    "userAgent": VISIONOS_UA,
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "IOS_PRODUCER_AUTH",
            short_tag: "IOSP+",
            endpoint_base: YT_BASE,
            client_id_header: "92",
            client_version: "0.147.945",
            user_agent: IOS_PRODUCER_UA,
            requires_cookie: true,
            send_cookie: true,
            prefer_hls_only: false,
            uses_cipher_solver: false,
            only_when_excluded: None,
            origin_header: Some(YT_ORIGIN),
            referer_header: Some("https://www.youtube.com/"),
            context_json: json!({
                "client": {
                    "clientName": "IOS_PRODUCER",
                    "clientVersion": "0.147.945",
                    "deviceMake": "Apple",
                    "deviceModel": "iPhone16,2",
                    "osName": "iPhone",
                    "osVersion": "18.3.2.22D82",
                    "userAgent": IOS_PRODUCER_UA,
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "TVHTML5",
            short_tag: "TV+",
            endpoint_base: YT_BASE,
            client_id_header: "7",
            client_version: "5.20260707",
            user_agent: TV_TIZEN_UA,
            requires_cookie: true,
            send_cookie: true,
            prefer_hls_only: false,
            uses_cipher_solver: true,
            only_when_excluded: None,
            origin_header: Some(YT_ORIGIN),
            referer_header: Some("https://www.youtube.com/"),
            context_json: json!({
                "client": {
                    "clientName": "TVHTML5",
                    "clientVersion": "5.20260707",
                    "clientScreen": "WATCH",
                    "userAgent": TV_TIZEN_UA,
                    "webpSupport": false,
                    "animatedWebpSupport": true,
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
        PlayerClientProfile {
            name: "WEB_REMIX",
            short_tag: "WEB",
            endpoint_base: YTM_BASE,
            client_id_header: "67",
            client_version: WEB_REMIX_VERSION,
            user_agent: WEB_REMIX_UA,
            requires_cookie: true,
            send_cookie: true,
            prefer_hls_only: false,
            uses_cipher_solver: true,
            only_when_excluded: None,
            origin_header: Some(YTM_ORIGIN),
            referer_header: Some("https://music.youtube.com/"),
            context_json: json!({
                "client": {
                    "clientName": "WEB_REMIX",
                    "clientVersion": WEB_REMIX_VERSION,
                    "hl": "en",
                    "gl": "US"
                }
            }),
        },
    ]
}

fn compact_playability_code(raw: &str) -> &'static str {
    let up = raw.to_ascii_uppercase();
    if up.contains("NO_HLS_MANIFEST") {
        "NO_HLS"
    } else if up.contains("HLS_ONLY") {
        "HLS_ONLY"
    } else if up.contains("SIGNATURE_CIPHER") || up.contains("CIPHER") {
        "CIPHER"
    } else if up.contains("NO_DIRECT_URL") {
        "NO_DIRECT_URL"
    } else if up.contains("LOGIN_REQUIRED") {
        "LOGIN_REQUIRED"
    } else if up.contains("AGE_") || up.contains("CONTENT_CHECK") {
        "AGE_RESTRICTED"
    } else if up.contains("UNPLAYABLE") {
        "UNPLAYABLE"
    } else if up.contains("EMPTY_AUDIO") || up.contains("NO_ADAPTIVE") {
        "NO_AUDIO"
    } else if up.contains("403") {
        "403"
    } else if up.contains("401") {
        "401"
    } else if up.contains("NETWORK") {
        "NET"
    } else {
        "ERROR"
    }
}

fn extract_short_google_http_error(body_text: &str) -> Option<String> {
    let parsed: Value = serde_json::from_str(body_text).ok()?;
    let msg = parsed
        .pointer("/error/message")
        .and_then(Value::as_str)?
        .trim();
    if msg.is_empty() {
        return None;
    }
    let clean: String = msg
        .chars()
        .filter(|&c| c >= ' ' && c != '|' && c != '\n' && c != '\r')
        .take(26)
        .collect();
    if clean.is_empty() {
        None
    } else {
        Some(clean)
    }
}

fn inject_visitor_data_into_context(base_context: &Value, visitor_data: Option<&str>) -> Value {
    let mut ctx = base_context.clone();
    if let Some(vd) = visitor_data.map(str::trim).filter(|s| !s.is_empty()) {
        if let Some(client_map) = ctx.get_mut("client").and_then(Value::as_object_mut) {
            client_map.insert("visitorData".to_string(), Value::String(vd.to_string()));
        }
    }
    ctx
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
        .or_else(|| {
            player_json
                .pointer("/playabilityStatus/messages/0")
                .and_then(Value::as_str)
        })
        .unwrap_or("")
        .trim();
    if reason.is_empty() {
        status.to_string()
    } else {
        format!("{}: {}", status, reason)
    }
}

/// Extracts the direct audio-only HLS media playlist (`#EXT-X-MEDIA:TYPE=AUDIO`, preferring `GROUP-ID="234"`
/// high-bitrate AAC) from a master `.m3u8` manifest so ExoPlayer streams pure audio segments immediately.
fn extract_audio_hls_playlist_from_manifest(manifest_body: &str) -> Option<String> {
    let mut best_uri: Option<String> = None;
    let mut best_rank = 0u8;
    for raw_line in manifest_body.lines() {
        let line = raw_line.trim();
        if !line.starts_with("#EXT-X-MEDIA:") || !line.contains("TYPE=AUDIO") {
            continue;
        }
        let uri_marker = "URI=\"";
        let start = match line.find(uri_marker) {
            Some(idx) => idx + uri_marker.len(),
            None => continue,
        };
        let rest = &line[start..];
        let end = match rest.find('"') {
            Some(idx) => idx,
            None => continue,
        };
        let uri = rest[..end].trim();
        if !uri.starts_with("https://") {
            continue;
        }
        let rank = if line.contains("GROUP-ID=\"234\"") {
            3
        } else if line.contains("DEFAULT=YES") {
            2
        } else {
            1
        };
        if rank > best_rank {
            best_rank = rank;
            best_uri = Some(uri.to_string());
        }
    }
    best_uri
}

fn resolve_best_hls_audio_url(master_url: &str, user_agent: &str) -> String {
    if let Ok(http) = shared_http_client() {
        if let Ok(resp) = http
            .get(master_url)
            .header("User-Agent", user_agent)
            .send()
        {
            if resp.status().is_success() {
                if let Ok(text) = resp.text() {
                    if let Some(audio_playlist) = extract_audio_hls_playlist_from_manifest(&text) {
                        return audio_playlist;
                    }
                }
            }
        }
    }
    master_url.to_string()
}

pub fn select_best_audio_stream_from_player_json(
    video_id: &str,
    player_json: &Value,
    user_agent: &str,
    client_name: &str,
) -> Result<StreamInfo, String> {
    select_audio_stream_with_mode(video_id, player_json, user_agent, client_name, false, false)
}

fn select_audio_stream_with_mode(
    video_id: &str,
    player_json: &Value,
    user_agent: &str,
    client_name: &str,
    prefer_hls_only: bool,
    allow_cipher_solve: bool,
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

    let hls_manifest_url = player_json
        .pointer("/streamingData/hlsManifestUrl")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|u| !u.is_empty())
        .map(str::to_string);

    if prefer_hls_only {
        return match hls_manifest_url {
            Some(hls_url) => {
                let direct_hls = if allow_cipher_solve || client_name.contains("HLS") {
                    resolve_best_hls_audio_url(&hls_url, user_agent)
                } else {
                    hls_url
                };
                Ok(StreamInfo {
                    video_id: video_id.to_string(),
                    expires_at_unix: extract_expire_unix(&direct_hls),
                    url: direct_hls,
                    user_agent: user_agent.to_string(),
                    mime_type: "application/x-mpegURL".to_string(),
                    codec: AudioCodec::Aac,
                    bitrate: 128_000,
                    sample_rate_hz: 44_100,
                    content_length: None,
                    loudness_db,
                    client_used: client_name.to_string(),
                    playability_status: "OK".to_string(),
                    is_hls: true,
                })
            }
            None => Err("NO_HLS_MANIFEST".to_string()),
        };
    }

    let adaptive_opt = player_json
        .pointer("/streamingData/adaptiveFormats")
        .and_then(Value::as_array);

    struct CandidateFormat<'a> {
        fmt: &'a Value,
        clean_mime: String,
        codec: AudioCodec,
        bitrate_bps: u64,
        sample_rate_hz: u32,
        content_length: Option<u64>,
        score: i64,
        has_direct_url: bool,
        has_cipher: bool,
    }

    let mut candidates: Vec<CandidateFormat<'_>> = Vec::new();
    let mut saw_ciphered_audio = false;
    let mut saw_audio_entry = false;

    if let Some(adaptive) = adaptive_opt {
        for fmt in adaptive {
            let raw_mime = fmt.get("mimeType").and_then(Value::as_str).unwrap_or("");
            let clean_mime = raw_mime.split(';').next().unwrap_or(raw_mime).trim();
            if clean_mime != "audio/mp4" && clean_mime != "audio/webm" {
                continue;
            }
            saw_audio_entry = true;

            let has_direct_url = fmt
                .get("url")
                .and_then(Value::as_str)
                .map(|u| !u.trim().is_empty())
                .unwrap_or(false);
            let has_cipher = fmt.get("signatureCipher").is_some() || fmt.get("cipher").is_some();

            if !has_direct_url {
                if has_cipher {
                    saw_ciphered_audio = true;
                }
                if !(allow_cipher_solve && has_cipher) {
                    continue;
                }
            }

            let itag = fmt.get("itag").and_then(Value::as_u64).unwrap_or(0);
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

            let itag_bonus: i64 = match itag {
                251 => 45_000,
                250 => 32_000,
                140 => 28_000,
                249 => 20_000,
                _ => 0,
            };
            let codec_bonus: i64 = match codec {
                AudioCodec::Opus => 25_000,
                AudioCodec::Aac => 18_000,
                AudioCodec::Unknown => 0,
            };
            let drc_penalty: i64 = if is_drc { -50_000 } else { 0 };
            let score = (bitrate_bps as i64) + itag_bonus + codec_bonus + drc_penalty;

            candidates.push(CandidateFormat {
                fmt,
                clean_mime: clean_mime.to_string(),
                codec,
                bitrate_bps,
                sample_rate_hz,
                content_length,
                score,
                has_direct_url,
                has_cipher,
            });
        }
    }

    // Sort highest quality first so we only decipher the winning audio format!
    candidates.sort_by(|a, b| b.score.cmp(&a.score));

    for cand in candidates {
        let resolved_url = if cand.has_direct_url && !allow_cipher_solve {
            cand.fmt
                .get("url")
                .and_then(Value::as_str)
                .map(|s| s.trim().to_string())
        } else if allow_cipher_solve && (cand.has_cipher || cand.has_direct_url) {
            crate::solver::decipher_adaptive_format_url(cand.fmt).ok()
        } else {
            None
        };

        if let Some(stream_url) = resolved_url.filter(|u| !u.is_empty()) {
            return Ok(StreamInfo {
                video_id: video_id.to_string(),
                expires_at_unix: extract_expire_unix(&stream_url),
                url: stream_url,
                user_agent: user_agent.to_string(),
                mime_type: cand.clean_mime,
                codec: cand.codec,
                bitrate: cand.bitrate_bps as u32,
                sample_rate_hz: cand.sample_rate_hz,
                content_length: cand.content_length,
                loudness_db,
                client_used: client_name.to_string(),
                playability_status: "OK".to_string(),
                is_hls: false,
            });
        }
    }

    // Native HLS fallback (critical on 4G mobile networks where only hlsManifestUrl is unencrypted)
    if let Some(hls_url) = hls_manifest_url {
        return Ok(StreamInfo {
            video_id: video_id.to_string(),
            expires_at_unix: extract_expire_unix(&hls_url),
            url: hls_url,
            user_agent: user_agent.to_string(),
            mime_type: "application/x-mpegURL".to_string(),
            codec: AudioCodec::Aac,
            bitrate: 128_000,
            sample_rate_hz: 44_100,
            content_length: None,
            loudness_db,
            client_used: client_name.to_string(),
            playability_status: "OK".to_string(),
            is_hls: true,
        });
    }

    Err(if saw_ciphered_audio {
        "SIGNATURE_CIPHER_ONLY: client returned only signatureCipher/n-param formats".to_string()
    } else if saw_audio_entry {
        "NO_DIRECT_URL: audio adaptiveFormats lacked direct url and no hlsManifestUrl".to_string()
    } else {
        "NO_ADAPTIVE_FORMATS: no audio formats or hlsManifestUrl".to_string()
    })
}

fn normalize_match_token(raw: &str) -> String {
    raw.chars()
        .filter(|c| c.is_alphanumeric() || c.is_whitespace())
        .flat_map(char::to_lowercase)
        .collect::<String>()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}

/// Automatic fallback for account-gated YouTube Music Art Tracks (e.g. `UKdnMvTsiUU` "Microdose"
/// by Jackson Laird returning `LOGIN_REQUIRED: Please sign in` when signed out):
/// Fetches public metadata via `/youtubei/v1/next`, locates an equivalent playable upload matching
/// title + artist + duration, and resolves its direct audio stream without cookies.
fn resolve_gated_art_track_mirror(
    client: &reqwest::blocking::Client,
    original_vid: &str,
) -> Option<StreamInfo> {
    let up_next = get_up_next(original_vid.to_string(), None).ok()?;
    let meta = up_next
        .iter()
        .find(|t| t.video_id == original_vid)
        .or_else(|| up_next.first())?;

    let norm_title = normalize_match_token(&meta.title);
    let norm_artist = normalize_match_token(&meta.artist);
    if norm_title.is_empty() || norm_artist.is_empty() {
        return None;
    }

    let query = format!("{} {}", meta.title, meta.artist);
    let search_body = json!({
        "context": {
            "client": {
                "clientName": "WEB",
                "clientVersion": "2.20250312.01.00",
                "hl": "en",
                "gl": "US"
            }
        },
        "query": query,
        "params": "EgIQAQ%3D%3D" // Videos filter
    });

    let resp = client
        .post(format!("{}/search?prettyPrint=false", YT_BASE))
        .header("User-Agent", WEB_REMIX_UA)
        .header("Content-Type", "application/json")
        .json(&search_body)
        .send()
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let root: Value = resp.json().ok()?;

    #[derive(Clone)]
    struct MirrorCandidate {
        video_id: String,
        score: i32,
    }

    fn collect_video_candidates(
        node: &Value,
        original_vid: &str,
        norm_title: &str,
        norm_artist: &str,
        target_dur: u32,
        out: &mut Vec<MirrorCandidate>,
    ) {
        match node {
            Value::Object(map) => {
                if let Some(vr) = map.get("videoRenderer") {
                    if let Some(cand_id) = vr
                        .get("videoId")
                        .and_then(Value::as_str)
                        .filter(|id| id.len() == 11 && *id != original_vid)
                    {
                        let raw_title = vr.get("title").map(runs_text).unwrap_or_default();
                        let raw_owner = vr
                            .get("ownerText")
                            .or_else(|| vr.get("longBylineText"))
                            .map(runs_text)
                            .unwrap_or_default();
                        let dur_txt = vr.get("lengthText").map(runs_text).unwrap_or_default();
                        let cand_dur = parse_duration_text(&dur_txt).unwrap_or(0);

                        let nt = normalize_match_token(&raw_title);
                        let no = normalize_match_token(&raw_owner);
                        let combined = format!("{} {}", nt, no);

                        let title_matches = nt.contains(norm_title);
                        let artist_matches = combined.contains(norm_artist)
                            || norm_artist
                                .split_whitespace()
                                .all(|tok| tok.len() >= 3 && combined.contains(tok));

                        let unwanted_variant = ["karaoke", "cover", "instrumental", "8d", "nightcore"]
                            .iter()
                            .any(|bad| nt.contains(bad) && !norm_title.contains(bad));

                        let dur_ok = target_dur == 0
                            || cand_dur == 0
                            || cand_dur.abs_diff(target_dur) <= 22;

                        if title_matches && artist_matches && !unwanted_variant && dur_ok {
                            let mut score = 100i32;
                            if target_dur > 0 && cand_dur > 0 {
                                score -= (cand_dur.abs_diff(target_dur) as i32) * 2;
                            }
                            if no.contains(norm_artist) {
                                score += 25;
                            }
                            if nt.contains("official audio") || no.contains("topic") {
                                score += 15;
                            }
                            out.push(MirrorCandidate {
                                video_id: cand_id.to_string(),
                                score,
                            });
                        }
                    }
                    return;
                }
                for v in map.values() {
                    collect_video_candidates(
                        v,
                        original_vid,
                        norm_title,
                        norm_artist,
                        target_dur,
                        out,
                    );
                }
            }
            Value::Array(arr) => {
                for v in arr {
                    collect_video_candidates(
                        v,
                        original_vid,
                        norm_title,
                        norm_artist,
                        target_dur,
                        out,
                    );
                }
            }
            _ => {}
        }
    }

    let mut cands = Vec::new();
    collect_video_candidates(
        &root,
        original_vid,
        &norm_title,
        &norm_artist,
        meta.duration_seconds,
        &mut cands,
    );
    cands.sort_by(|a, b| b.score.cmp(&a.score));

    for cand in cands.into_iter().take(3) {
        if let Ok(mut resolved) =
            resolve_audio_stream_internal(&cand.video_id, None, &[], false)
        {
            resolved.video_id = original_vid.to_string();
            resolved.client_used = format!("{}_MIRROR", resolved.client_used);
            return Some(resolved);
        }
    }
    None
}

#[uniffi::export]
pub fn resolve_audio_stream_excluding(
    video_id: String,
    cookie: Option<String>,
    excluded_clients: Vec<String>,
) -> Result<StreamInfo, CoreError> {
    resolve_audio_stream_internal(video_id.trim(), cookie.as_deref(), &excluded_clients, true)
}

/// Invalidates any stale cached stream URL for `video_id` and immediately resolves a fresh stream,
/// optionally excluding `failed_client` when a client repeatedly hits CDN 403.
#[uniffi::export]
pub fn refresh_audio_stream(
    video_id: String,
    failed_client: Option<String>,
    exclude_failed_client: bool,
    cookie: Option<String>,
) -> Result<StreamInfo, CoreError> {
    let vid = video_id.trim();
    invalidate_cached_stream(vid.to_string());
    let mut excluded = Vec::new();
    if exclude_failed_client {
        if let Some(c) = failed_client.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) {
            excluded.push(c);
        }
    }
    resolve_audio_stream_internal(vid, cookie.as_deref(), &excluded, true)
}

fn resolve_audio_stream_internal(
    vid: &str,
    cookie: Option<&str>,
    excluded_clients: &[String],
    allow_mirror_fallback: bool,
) -> Result<StreamInfo, CoreError> {
    if vid.len() != 11 {
        return Err(CoreError::InvalidInput {
            reason: "YouTube video_id must be 11 characters".to_string(),
        });
    }

    // 0 ms RAM cache fast-path when no client exclusions are requested
    if excluded_clients.is_empty() {
        if let Some(cached) = get_cached_stream(vid) {
            return Ok(cached);
        }
    }

    let client = shared_http_client()?;
    let yt_visitor_data = get_or_fetch_yt_visitor_data(client);
    let sanitized_cookie = cookie
        .map(sanitize_cookie_header)
        .filter(|c| !c.is_empty());
    let clean_cookie = sanitized_cookie.as_deref();
    let has_valid_auth_cookie = clean_cookie
        .and_then(|c| compute_sapisidhash_header_for_origin(c, unix_now(), YT_ORIGIN))
        .is_some();
    let mut diagnostics: Vec<String> = Vec::new();
    let mut saw_login_or_age_gate = false;
    let mut cached_sts: Option<Option<u32>> = None;

    for profile in player_client_profiles() {
        if let Some(required_ex) = profile.only_when_excluded {
            let parent_excluded = excluded_clients
                .iter()
                .any(|ex| ex.eq_ignore_ascii_case(required_ex));
            if !parent_excluded {
                continue;
            }
        }

        if excluded_clients
            .iter()
            .any(|ex| ex.eq_ignore_ascii_case(profile.name))
        {
            diagnostics.push(format!("{}:CDN_403", profile.short_tag));
            continue;
        }

        if profile.requires_cookie && !has_valid_auth_cookie {
            continue;
        }

        let host_visitor = if profile.endpoint_base == YTM_BASE {
            get_or_fetch_ytm_visitor_data(client, clean_cookie)
        } else {
            yt_visitor_data.clone()
        };

        let url = format!("{}/player?prettyPrint=false", profile.endpoint_base);
        let context_with_visitor =
            inject_visitor_data_into_context(&profile.context_json, host_visitor.as_deref());
        let mut body = json!({
            "context": context_with_visitor,
            "videoId": vid,
            "contentCheckOk": true,
            "racyCheckOk": true
        });

        // Attach signatureTimestamp (`sts`) for TVHTML5 and WEB_REMIX so YouTube includes
        // decipherable `adaptiveFormats` instead of omitting audio URLs (`NO_DIRECT_URL`)!
        if profile.uses_cipher_solver {
            let sts_opt = *cached_sts
                .get_or_insert_with(crate::solver::get_or_fetch_signature_timestamp);
            if let Some(sts) = sts_opt {
                if let Some(obj) = body.as_object_mut() {
                    obj.insert(
                        "playbackContext".to_string(),
                        json!({
                            "contentPlaybackContext": {
                                "signatureTimestamp": sts
                            }
                        }),
                    );
                }
            }
        }

        let mut req = client
            .post(&url)
            .header("User-Agent", profile.user_agent)
            .header("X-YouTube-Client-Name", profile.client_id_header)
            .header("X-YouTube-Client-Version", profile.client_version)
            .header("Content-Type", "application/json");

        if let Some(ref vd) = host_visitor {
            req = req.header("X-Goog-Visitor-Id", vd.as_str());
        }

        // CRITICAL HTTP/2 FIX: Attach Origin, X-Origin, and Referer AT MOST ONCE!
        let effective_origin = if profile.send_cookie {
            Some(profile.origin_header.unwrap_or(YT_ORIGIN))
        } else {
            profile.origin_header
        };
        let effective_referer = match (profile.referer_header, effective_origin) {
            (Some(r), _) => Some(r.to_string()),
            (None, Some(orig)) => Some(format!("{}/", orig)),
            (None, None) => None,
        };

        if let Some(orig) = effective_origin {
            req = req.header("Origin", orig).header("X-Origin", orig);
        }
        if let Some(ref referer) = effective_referer {
            req = req.header("Referer", referer.as_str());
        }

        if profile.send_cookie {
            if let Some(raw_cookie) = clean_cookie {
                let hash_origin = effective_origin.unwrap_or(YT_ORIGIN);
                req = req
                    .header("Cookie", raw_cookie)
                    .header("X-Goog-AuthUser", "0");
                if let Some(auth) =
                    compute_sapisidhash_header_for_origin(raw_cookie, unix_now(), hash_origin)
                {
                    req = req.header("Authorization", auth);
                }
            }
        }

        match req.json(&body).send() {
            Ok(resp) if resp.status().is_success() => match resp.json::<Value>() {
                Ok(player_json) => {
                    if !profile.send_cookie && profile.endpoint_base == YT_BASE {
                        if let Some(vd) = extract_visitor_data_str(&player_json) {
                            store_yt_visitor_data(&vd);
                        }
                    }
                    match select_audio_stream_with_mode(
                        vid,
                        &player_json,
                        profile.user_agent,
                        profile.name,
                        profile.prefer_hls_only,
                        profile.uses_cipher_solver,
                    ) {
                        Ok(stream) => {
                            put_cached_stream(vid, &stream);
                            return Ok(stream);
                        }
                        Err(playability) => {
                            let code = compact_playability_code(&playability);
                            if matches!(code, "LOGIN_REQUIRED" | "AGE_RESTRICTED" | "UNPLAYABLE") {
                                saw_login_or_age_gate = true;
                            }
                            diagnostics.push(format!("{}:{}", profile.short_tag, code));
                        }
                    }
                }
                Err(_) => {
                    diagnostics.push(format!("{}:PARSE", profile.short_tag));
                }
            },
            Ok(resp) => {
                let code = resp.status().as_u16();
                let body_txt = resp.text().unwrap_or_default();
                if code == 400 {
                    if let Some(short_msg) = extract_short_google_http_error(&body_txt) {
                        diagnostics.push(format!("{}:400({})", profile.short_tag, short_msg));
                    } else {
                        diagnostics.push(format!("{}:400", profile.short_tag));
                    }
                } else {
                    diagnostics.push(format!("{}:{}", profile.short_tag, code));
                }
            }
            Err(_) => {
                diagnostics.push(format!("{}:NET", profile.short_tag));
            }
        }
    }

    // Gated Art-Track mirror fallback (e.g. Microdose `UKdnMvTsiUU` when signed-out or account-gated)
    if allow_mirror_fallback && saw_login_or_age_gate {
        if let Some(mirror_stream) = resolve_gated_art_track_mirror(client, vid) {
            put_cached_stream(vid, &mirror_stream);
            return Ok(mirror_stream);
        }
    }

    let summary = if diagnostics.is_empty() {
        "UNPLAYABLE".to_string()
    } else {
        diagnostics.join(" | ")
    };

    Err(CoreError::NotFound { reason: summary })
}

/// Async YouTube Music Native Lyrics extractor (Provider 4):
/// Queries `/youtubei/v1/next` for `MPLYt_...` lyrics tab `browseId`, then `/youtubei/v1/browse`,
/// parsing either `timedLyricsData` (`LineByLine`) or `musicDescriptionShelfRenderer` (`Static`).
pub(crate) async fn fetch_ytm_native_lyrics_async(
    client: &reqwest::Client,
    video_id: &str,
    cookie: Option<&str>,
) -> Option<crate::lrc::ParsedLyrics> {
    let vid = video_id.trim();
    if vid.len() != 11 {
        return None;
    }

    async fn post_ytm_async(
        client: &reqwest::Client,
        endpoint: &str,
        body: &Value,
        cookie: Option<&str>,
    ) -> Option<Value> {
        let url = format!("{}/{}?prettyPrint=false", YTM_BASE, endpoint);
        let mut req = client
            .post(&url)
            .header("User-Agent", WEB_REMIX_UA)
            .header("Origin", YTM_ORIGIN)
            .header("Referer", "https://music.youtube.com/")
            .header("X-Origin", YTM_ORIGIN)
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", WEB_REMIX_VERSION)
            .header("Content-Type", "application/json");

        if let Some(raw_cookie) = cookie.map(str::trim).filter(|c| !c.is_empty()) {
            req = req
                .header("Cookie", raw_cookie)
                .header("X-Goog-AuthUser", "0");
            if let Some(auth) = compute_sapisidhash_header(raw_cookie, unix_now()) {
                req = req.header("Authorization", auth);
            }
        }
        if let Some(vd) = read_cached_ytm_visitor_data() {
            req = req.header("X-Goog-Visitor-Id", vd);
        }

        let resp = req.json(body).send().await.ok()?;
        if !resp.status().is_success() {
            return None;
        }
        resp.json::<Value>().await.ok()
    }

    fn find_lyrics_browse_id(v: &Value) -> Option<String> {
        match v {
            Value::Object(map) => {
                if let Some(bid) = map.get("browseId").and_then(Value::as_str) {
                    if bid.starts_with("MPLYt") {
                        return Some(bid.to_string());
                    }
                }
                for child in map.values() {
                    if let Some(found) = find_lyrics_browse_id(child) {
                        return Some(found);
                    }
                }
                None
            }
            Value::Array(arr) => arr.iter().find_map(find_lyrics_browse_id),
            _ => None,
        }
    }

    fn extract_timed_or_static_ytm_lyrics(root: &Value) -> Option<crate::lrc::ParsedLyrics> {
        fn find_timed_array<'a>(v: &'a Value) -> Option<&'a Vec<Value>> {
            match v {
                Value::Object(map) => {
                    if let Some(arr) = map.get("timedLyricsData").and_then(Value::as_array) {
                        if !arr.is_empty() {
                            return Some(arr);
                        }
                    }
                    map.values().find_map(find_timed_array)
                }
                Value::Array(arr) => arr.iter().find_map(find_timed_array),
                _ => None,
            }
        }

        if let Some(timed_arr) = find_timed_array(root) {
            let mut lines = Vec::new();
            for item in timed_arr {
                let text = item
                    .get("lyricLine")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .trim();
                let start_ms = item
                    .pointer("/cueRange/startTimeMilliseconds")
                    .and_then(|v| {
                        v.as_str()
                            .and_then(|s| s.parse::<f64>().ok())
                            .or_else(|| v.as_f64())
                    });
                if let Some(ms) = start_ms {
                    let sec = (ms / 1000.0).max(0.0);
                    lines.push(crate::lrc::LrcLine {
                        time_sec: Some(sec),
                        time_tag: crate::lrc::format_time_tag(sec, false),
                        text: text.to_string(),
                        words: Vec::new(),
                    });
                }
            }
            if lines.iter().any(|l| !l.text.is_empty()) {
                return Some(crate::lrc::ParsedLyrics {
                    is_synced: true,
                    is_word_synced: false,
                    meta: crate::lrc::LrcMetadata {
                        title: String::new(),
                        artist: String::new(),
                        album: String::new(),
                        author: "YouTube Music".to_string(),
                        offset_ms: 0,
                    },
                    lines,
                });
            }
        }

        fn find_description_text(v: &Value) -> Option<String> {
            match v {
                Value::Object(map) => {
                    if let Some(shelf) = map.get("musicDescriptionShelfRenderer") {
                        let txt = shelf
                            .get("description")
                            .map(runs_text)
                            .unwrap_or_default();
                        if !txt.trim().is_empty() {
                            return Some(txt);
                        }
                    }
                    map.values().find_map(find_description_text)
                }
                Value::Array(arr) => arr.iter().find_map(find_description_text),
                _ => None,
            }
        }

        let plain = find_description_text(root)?;
        let lines: Vec<crate::lrc::LrcLine> = plain
            .lines()
            .map(str::trim)
            .filter(|l| !l.is_empty())
            .map(|l| crate::lrc::LrcLine {
                time_sec: None,
                time_tag: String::new(),
                text: l.to_string(),
                words: Vec::new(),
            })
            .collect();
        if lines.is_empty() {
            return None;
        }
        Some(crate::lrc::ParsedLyrics {
            is_synced: false,
            is_word_synced: false,
            meta: crate::lrc::LrcMetadata {
                title: String::new(),
                artist: String::new(),
                album: String::new(),
                author: "YouTube Music".to_string(),
                offset_ms: 0,
            },
            lines,
        })
    }

    let next_body = json!({
        "context": web_remix_context("es"),
        "videoId": vid
    });
    let next_json = post_ytm_async(client, "next", &next_body, cookie).await?;
    let browse_id = find_lyrics_browse_id(&next_json)?;

    let browse_body = json!({
        "context": web_remix_context("es"),
        "browseId": browse_id
    });
    let browse_json = post_ytm_async(client, "browse", &browse_body, cookie).await?;
    extract_timed_or_static_ytm_lyrics(&browse_json)
}

#[uniffi::export]
pub fn resolve_audio_stream(
    video_id: String,
    cookie: Option<String>,
) -> Result<StreamInfo, CoreError> {
    resolve_audio_stream_excluding(video_id, cookie, Vec::new())
}

/// Pre-resolves up to 6 upcoming/visible track stream URLs in parallel over the persistent
/// HTTP/2 connection pool and stores them in the 4-hour RAM cache for 0 ms instant playback.
#[uniffi::export]
pub fn prefetch_streams(video_ids: Vec<String>, cookie: Option<String>) {
    let mut pending: Vec<String> = Vec::new();
    for raw in video_ids {
        let vid = raw.trim();
        if vid.len() != 11 {
            continue;
        }
        if pending.iter().any(|p| p == vid) {
            continue;
        }
        if get_cached_stream(vid).is_some() {
            continue;
        }
        pending.push(vid.to_string());
        if pending.len() >= 6 {
            break;
        }
    }

    if pending.is_empty() {
        return;
    }

    // Resolve in small parallel chunks (max 3 concurrent requests over shared HTTP/2 pool)
    let cookie_ref = cookie.as_deref();
    for chunk in pending.chunks(3) {
        std::thread::scope(|s| {
            for vid in chunk {
                let vid_owned = vid.clone();
                let cookie_owned = cookie_ref.map(str::to_string);
                s.spawn(move || {
                    let _ = resolve_audio_stream_excluding(vid_owned, cookie_owned, Vec::new());
                });
            }
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn computes_deterministic_sapisidhash_for_ytm_and_yt_origins() {
        let cookie = "VISITOR_INFO1_LIVE=xyz; SAPISID=AbCdEf123456/7890; __Secure-3PAPISID=Sec3PVal";
        let ytm_header = compute_sapisidhash_header(cookie, 1_700_000_000).unwrap();
        let yt_header =
            compute_sapisidhash_header_for_origin(cookie, 1_700_000_000, YT_ORIGIN).unwrap();
        assert!(ytm_header.starts_with("SAPISIDHASH 1700000000_"));
        assert!(ytm_header.contains("SAPISID3PHASH 1700000000_"));
        assert_ne!(ytm_header, yt_header, "Origin must participate in SAPISIDHASH");
        let first_token = ytm_header.split_whitespace().nth(1).unwrap();
        let hash_part = first_token.split('_').nth(1).unwrap();
        assert_eq!(hash_part.len(), 40);
    }

    #[test]
    fn ram_stream_cache_serves_hits_evicts_at_200_and_invalidates() {
        let mut cache = StreamRamCache::default();
        let now = 1_800_000_000;
        for i in 0..205u32 {
            let vid = format!("vid{:08}", i);
            let s = StreamInfo {
                video_id: vid.clone(),
                url: format!("https://rr1.googlevideo.com/videoplayback?id={}", i),
                user_agent: "TestUA".to_string(),
                mime_type: "audio/webm".to_string(),
                codec: AudioCodec::Opus,
                bitrate: 160_000,
                sample_rate_hz: 48_000,
                content_length: Some(1024),
                expires_at_unix: now + 20_000,
                loudness_db: None,
                client_used: "ANDROID_VR".to_string(),
                playability_status: "OK".to_string(),
                is_hls: false,
            };
            cache.insert(vid, s, now);
        }
        assert_eq!(cache.entries.len(), STREAM_CACHE_MAX_ENTRIES);
        assert!(cache.get_valid("vid00000000", now).is_none(), "Oldest entry beyond 200 evicted");
        assert!(cache.get_valid("vid00000204", now).is_some(), "Newest entry cached");
        assert!(
            cache.get_valid("vid00000204", now + STREAM_CACHE_TTL_SECS + 1).is_none(),
            "Entry expired after 4h TTL"
        );

        let vid = "abc12345678".to_string();
        let s = StreamInfo {
            video_id: vid.clone(),
            url: "https://rr1.googlevideo.com/videoplayback".to_string(),
            user_agent: "TestUA".to_string(),
            mime_type: "audio/webm".to_string(),
            codec: AudioCodec::Opus,
            bitrate: 160_000,
            sample_rate_hz: 48_000,
            content_length: None,
            expires_at_unix: now + 20_000,
            loudness_db: None,
            client_used: "ANDROID_VR".to_string(),
            playability_status: "OK".to_string(),
            is_hls: false,
        };
        cache.insert(vid.clone(), s, now);
        cache.remove(&vid);
        assert!(cache.get_valid(&vid, now).is_none());
    }

    #[test]
    fn sanitizes_cookies_and_selects_ios_hls_manifest_when_no_direct_adaptive_url() {
        let dirty_cookie = "SAPISID=Abc/123;\r\n ; empty= ; broken=\"val; __Secure-3PAPISID=Xyz/456; SAPISID=Newer/999";
        let cleaned = sanitize_cookie_header(dirty_cookie);
        assert_eq!(
            cleaned,
            "SAPISID=Newer/999; broken=val; __Secure-3PAPISID=Xyz/456"
        );

        let ios_hls_payload = json!({
            "playabilityStatus": { "status": "OK" },
            "streamingData": {
                "hlsManifestUrl": "https://manifest.googlevideo.com/api/manifest/hls_variant/expire/1899999999/file/index.m3u8",
                "adaptiveFormats": [
                    {
                        "itag": 140,
                        "mimeType": "audio/mp4; codecs=\"mp4a.40.2\""
                    }
                ]
            }
        });
        let hls_stream = select_best_audio_stream_from_player_json(
            "u7O1BxLPGRY",
            &ios_hls_payload,
            "IOS_UA",
            "IOS",
        )
        .expect("should fall back to IOS hlsManifestUrl");
        assert!(hls_stream.is_hls);
        assert_eq!(hls_stream.mime_type, "application/x-mpegURL");
        assert_eq!(hls_stream.expires_at_unix, 1_899_999_999);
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
        .expect("should pick opus itag 251 stream");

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
    fn reports_explicit_signature_cipher_diagnostic() {
        let cipher_payload = json!({
            "playabilityStatus": { "status": "OK" },
            "streamingData": {
                "adaptiveFormats": [
                    {
                        "itag": 251,
                        "mimeType": "audio/webm; codecs=\"opus\"",
                        "signatureCipher": "s=abcdef&sp=sig&url=https%3A%2F%2Frr1.googlevideo.com"
                    }
                ]
            }
        });
        let err = select_best_audio_stream_from_player_json(
            "dQw4w9WgXcQ",
            &cipher_payload,
            "UA",
            "TVHTML5",
        )
        .unwrap_err();
        assert!(err.contains("SIGNATURE_CIPHER_ONLY"));
    }

    fn list_item(title: &str, video: Option<&str>, kind_runs: Value) -> Value {
        let mut item = json!({
            "flexColumns": [
                { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": title }] } } },
                { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": kind_runs } } }
            ]
        });
        if let Some(id) = video {
            item["playlistItemData"] = json!({ "videoId": id, "playlistSetVideoId": format!("SET{id}") });
        }
        json!({ "musicResponsiveListItemRenderer": item })
    }

    #[test]
    fn parses_unfiltered_search_with_card_and_loose_items() {
        let artist_link = json!({ "browseEndpoint": { "browseId": "UCradiohead" } });
        let mut album = list_item("OK Computer", None, json!([{ "text": "Álbum" }]));
        album["musicResponsiveListItemRenderer"]["navigationEndpoint"] =
            json!({ "browseEndpoint": { "browseId": "MPREb_ok" } });
        let root = json!({ "contents": [
            { "musicCardShelfRenderer": {
                "title": { "runs": [{ "text": "Radiohead", "navigationEndpoint": artist_link }] },
                "subtitle": { "runs": [{ "text": "Artista" }] },
                "contents": [list_item("Creep", Some("AAAAAAAAAAA"), json!([{ "text": "Canción" }, { "text": "3:59" }]))]
            } },
            { "itemSectionRenderer": { "contents": [
                list_item("Creep", Some("AAAAAAAAAAA"), json!([{ "text": "Canción" }]))
            ] } },
            { "itemSectionRenderer": { "contents": [
                list_item("Entrevista", Some("BBBBBBBBBBB"), json!([{ "text": "Episodio" }]))
            ] } },
            { "itemSectionRenderer": { "contents": [album] } }
        ] });
        let (tracks, collections) = parse_search_json(&root);
        assert_eq!(tracks.len(), 1, "repeats and podcasts are left out");
        assert_eq!(tracks[0].artist, "Radiohead");
        assert_eq!(tracks[0].artist_id.as_deref(), Some("UCradiohead"));
        let kinds: Vec<_> = collections.iter().map(|c| c.kind).collect();
        assert_eq!(kinds, [MediaItemKind::Artist, MediaItemKind::Album]);
    }

    #[test]
    fn playlist_pages_ignore_suggestions_and_edits_skip_known_songs() {
        let root = json!({
            "a": { "musicShelfRenderer": { "contents": [list_item("Sugerida", Some("SSSSSSSSSSS"), json!([]))] } },
            "b": { "musicPlaylistShelfRenderer": { "contents": [
                list_item("Uno", Some("AAAAAAAAAAA"), json!([])),
                list_item("Dos", Some("BBBBBBBBBBB"), json!([])),
                { "continuationItemRenderer": { "continuationEndpoint": { "continuationCommand": { "token": "NEXT" } } } }
            ] } }
        });
        let (entries, next) = parse_playlist_page(&root);
        assert_eq!(entries.len(), 2);
        assert_eq!(next.as_deref(), Some("NEXT"));

        let add = vec!["AAAAAAAAAAA".to_string(), "CCCCCCCCCCC".to_string()];
        let actions = playlist_edit_actions(&entries, &add, &["BBBBBBBBBBB".to_string()]);
        assert_eq!(
            actions,
            [
                json!({ "action": "ACTION_REMOVE_VIDEO", "removedVideoId": "BBBBBBBBBBB", "setVideoId": "SETBBBBBBBBBBB" }),
                json!({ "action": "ACTION_ADD_VIDEO", "addedVideoId": "CCCCCCCCCCC" }),
            ]
        );
    }

    #[test]
    #[ignore = "hits the live YouTube Music API"]
    fn live_search_artist_and_playlist() {
        let all = search_music("radiohead".into(), SearchFilter::All, None).unwrap();
        println!("all: {} tracks, {} collections", all.tracks.len(), all.collections.len());
        for t in &all.tracks { println!("  {} | {} | {:?}", t.title, t.artist, t.artist_id); }
        for c in &all.collections { println!("  {:?} {} | {}", c.kind, c.title, c.subtitle); }
        assert!(all.tracks.len() > 3 && all.collections.len() > 3);
        for f in [SearchFilter::Songs, SearchFilter::Albums, SearchFilter::Artists, SearchFilter::Playlists] {
            let r = search_music("radiohead".into(), f, None).unwrap();
            println!("{f:?}: {} {}", r.tracks.len(), r.collections.len());
            assert!(r.tracks.len() + r.collections.len() > 2);
        }

        let artist = all.collections.iter().find(|c| c.kind == MediaItemKind::Artist).unwrap();
        let page = get_artist_page(artist.browse_id.clone(), None, "es".into()).unwrap();
        println!("{} {:?} {:?} thumbs {}", page.name, page.subscribers, page.monthly_listeners, page.thumbnails.len());
        for s in &page.shelves {
            println!("  {} t{} c{} {:?}", s.title, s.tracks.len(), s.collections.len(), s.more_browse_id);
        }
        assert!(!page.top_songs.is_empty() && page.shelves.len() > 2);
        let more = page.shelves.iter().find(|s| s.more_params.is_some()).unwrap();
        let full = get_artist_shelf(more.more_browse_id.clone().unwrap(), more.more_params.clone(), None, "es".into()).unwrap();
        println!("more: {}", full.sections.iter().map(|s| s.collections.len()).sum::<usize>());
        assert!(full.sections.iter().any(|s| s.collections.len() >= more.collections.len()));

        let songs = get_playlist_tracks(page.top_songs_browse_id.unwrap(), None).unwrap();
        println!("top songs playlist: {}", songs.len());
        assert!(songs.len() > 100, "must follow pages");
        let next = get_up_next("ZVgHPSyEIqk".into(), None).unwrap();
        println!("up next with artist id: {}/{}", next.iter().filter(|t| t.artist_id.is_some()).count(), next.len());
    }

    #[test]
    #[ignore = "hits the live YouTube Music API"]
    fn live_home_feed_pages_bring_new_shelves() {
        let first = get_home_feed(None, "es".to_string()).expect("home");
        let token = first.continuation_token.expect("home has a next page");
        let second = get_home_feed_page(token, None, "es".to_string()).expect("page 2");
        assert!(!second.sections.is_empty());
        assert_ne!(first.sections, second.sections);
        for id in ["FEmusic_explore", "FEmusic_charts"] {
            let extra = get_browse_shelves(id.to_string(), None, "es".to_string()).expect(id);
            assert!(!extra.sections.is_empty(), "{id} returned no shelves");
            for s in &extra.sections {
                println!("{id}: {} t={} c={}", s.title, s.tracks.len(), s.collections.len());
            }
        }
    }

    #[test]
    #[ignore = "Live network test: Vocalec u7O1BxLPGRY x3 consecutive 200/206 + Jackson Laird Microdose UKdnMvTsiUU + yt-dlp/ejs cipher solve"]
    fn live_resolves_public_video_and_verifies_http_206_audio_bytes() {
        clear_stream_cache();
        let http = shared_http_client().unwrap();

        let append_range_query = |base_url: &str, start: u64, end: u64| -> String {
            if base_url.contains('?') {
                format!("{}&range={}-{}", base_url, start, end)
            } else {
                format!("{}?range={}-{}", base_url, start, end)
            }
        };

        // 1. "i wanna go to the moon" — Vocalec (u7O1BxLPGRY):
        //    MUST resolve & return HTTP 200/206 THREE CONSECUTIVE TIMES without 403!
        //    - Attempt 1: Cold resolution + 512 KiB `&range=0-524287` chunk read
        //    - Attempt 2: Cached replay (`0 ms`) + `&range=0-524287` chunk read
        //    - Attempt 3: Forced `refresh_audio_stream` cache-invalidation + `&range=0-524287` chunk read
        for attempt in 1..=3 {
            let t0 = std::time::Instant::now();
            let vocalec = if attempt == 3 {
                refresh_audio_stream(
                    "u7O1BxLPGRY".to_string(),
                    Some("VISIONOS".to_string()),
                    false,
                    None,
                )
                .expect("Vocalec refresh_audio_stream attempt 3 must succeed")
            } else {
                resolve_audio_stream("u7O1BxLPGRY".to_string(), None)
                    .expect("Vocalec u7O1BxLPGRY must resolve")
            };
            let elapsed_us = t0.elapsed().as_micros();

            let target_url = if vocalec.is_hls {
                vocalec.url.clone()
            } else {
                append_range_query(&vocalec.url, 0, 524_287)
            };

            let resp = http
                .get(&target_url)
                .header("User-Agent", &vocalec.user_agent)
                .header("Accept-Encoding", "identity")
                .send()
                .expect("Vocalec googlevideo chunk fetch must succeed");
            let code = resp.status().as_u16();
            let bytes_len = resp.bytes().map(|b| b.len()).unwrap_or(0);
            println!(
                "[LIVE VOCALEC u7O1BxLPGRY #{}/3] client={} is_hls={} mime={} bitrate={} resolve={}us HTTP {} bytes={}",
                attempt,
                vocalec.client_used,
                vocalec.is_hls,
                vocalec.mime_type,
                vocalec.bitrate,
                elapsed_us,
                code,
                bytes_len
            );
            assert!(
                code == 200 || code == 206,
                "Vocalec attempt {} expected HTTP 200/206, got {}",
                attempt,
                code
            );
            assert!(bytes_len > 1024, "Expected real audio payload bytes, got {}", bytes_len);
        }

        // 2. "Microdose" — Jackson Laird (`UKdnMvTsiUU`):
        //    MUST resolve with playable audio (HTTP 200/206) without falling into CIPHER or WV:TIMEOUT!
        let t_micro = std::time::Instant::now();
        let microdose = resolve_audio_stream("UKdnMvTsiUU".to_string(), None)
            .expect("Microdose UKdnMvTsiUU by Jackson Laird must resolve to playable audio");
        let micro_ms = t_micro.elapsed().as_millis();
        let micro_target = if microdose.is_hls {
            microdose.url.clone()
        } else {
            append_range_query(&microdose.url, 0, 524_287)
        };
        let micro_resp = http
            .get(&micro_target)
            .header("User-Agent", &microdose.user_agent)
            .header("Accept-Encoding", "identity")
            .send()
            .expect("Microdose googlevideo fetch must succeed");
        let micro_code = micro_resp.status().as_u16();
        let micro_bytes = micro_resp.bytes().map(|b| b.len()).unwrap_or(0);
        println!(
            "[LIVE MICRODOSE UKdnMvTsiUU] client={} is_hls={} mime={} bitrate={} resolve={}ms HTTP {} bytes={}",
            microdose.client_used,
            microdose.is_hls,
            microdose.mime_type,
            microdose.bitrate,
            micro_ms,
            micro_code,
            micro_bytes
        );
        assert!(
            micro_code == 200 || micro_code == 206,
            "Microdose expected HTTP 200/206, got {}",
            micro_code
        );
        assert!(micro_bytes > 1024, "Microdose expected real audio bytes, got {}", micro_bytes);

        // 3. Live `TVHTML5` `signatureCipher` + `n` deciphering verification via `yt-dlp/ejs`:
        //    Request a ciphered `TVHTML5` stream with `sts` and verify `decipher_adaptive_format_url`
        //    produces a `googlevideo.com` URL returning HTTP 200!
        let sts = crate::solver::get_or_fetch_signature_timestamp()
            .expect("Must extract live YouTube signatureTimestamp (sts)");
        let tv_body = json!({
            "context": {
                "client": {
                    "clientName": "TVHTML5",
                    "clientVersion": "5.20260707",
                    "clientScreen": "WATCH",
                    "userAgent": TV_TIZEN_UA,
                    "hl": "en",
                    "gl": "US"
                }
            },
            "playbackContext": {
                "contentPlaybackContext": {
                    "signatureTimestamp": sts
                }
            },
            "videoId": "4NRXx6U8ABQ",
            "contentCheckOk": true,
            "racyCheckOk": true
        });
        let tv_json: Value = http
            .post(format!("{}/player?prettyPrint=false", YT_BASE))
            .header("User-Agent", TV_TIZEN_UA)
            .header("X-YouTube-Client-Name", "7")
            .header("X-YouTube-Client-Version", "5.20260707")
            .header("Origin", YT_ORIGIN)
            .json(&tv_body)
            .send()
            .expect("TVHTML5 player call should succeed")
            .json()
            .expect("TVHTML5 valid JSON");

        if tv_json.pointer("/playabilityStatus/status").and_then(Value::as_str) == Some("OK") {
            let tv_stream = select_audio_stream_with_mode(
                "4NRXx6U8ABQ",
                &tv_json,
                TV_TIZEN_UA,
                "TVHTML5",
                false,
                true,
            )
            .expect("yt-dlp/ejs must decipher TVHTML5 signatureCipher + n");
            let tv_probe = http
                .get(append_range_query(&tv_stream.url, 0, 65_535))
                .header("User-Agent", &tv_stream.user_agent)
                .header("Accept-Encoding", "identity")
                .send()
                .expect("Deciphered TVHTML5 stream probe should succeed");
            let tv_code = tv_probe.status().as_u16();
            println!(
                "[LIVE EJS CIPHER SOLVER TVHTML5] sts={} mime={} bitrate={} HTTP {}",
                sts, tv_stream.mime_type, tv_stream.bitrate, tv_code
            );
            assert!(
                tv_code == 200 || tv_code == 206,
                "Deciphered TVHTML5 stream expected HTTP 200/206, got {}",
                tv_code
            );
        }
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
