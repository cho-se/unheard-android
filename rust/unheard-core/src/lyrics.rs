use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::{HashMap, VecDeque};
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

use crate::auth::{normalize_unheard_token, UNHEARD_API_BASE};
use crate::innertube::fetch_ytm_native_lyrics_async;
use crate::lrc::{format_time_tag, parse_lrc, LrcLine, LrcMetadata, LrcWord, ParsedLyrics};
use crate::{
    build_http_client, shared_async_http_client, shared_tokio_runtime, CoreError,
};

const LYRICS_PROVIDER_TIMEOUT_MS: u64 = 3_500;
const LYRICS_CACHE_MAX_ENTRIES: usize = 120;

const BETTER_LYRICS_API_URL: &str = "https://lyrics-api.boidu.dev/getLyrics";
const LYRICSPLUS_API_URL: &str = "https://lyricsplus.atomix.one/v2/lyrics/get";
const LRCLIB_BASE_URL: &str = "https://lrclib.net/api";

static NOISY_TITLE_TAG_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(
        r"(?i)[\(\[\{]\s*(?:official\s*(?:music\s*)?(?:video|audio|lyric\s*video|visualizer)|lyric\s*video|lyrics?|visualizer|audio|explicit|clean|hd|hq|4k|remaster(?:ed)?(?:\s*\d{2,4})?|live(?:\s+at\b[^\)\]\}]*)?|feat\.?\s+[^\)\]\}]+|ft\.?\s+[^\)\]\}]+)\s*[\)\]\}]",
    )
    .unwrap()
});
static TRAILING_FEAT_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?i)\s+(?:feat\.?|ft\.?|featuring)\s+.+$").unwrap());
static TRAILING_DASH_SUFFIX_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(
        r"(?i)\s+-\s+(?:official\s*(?:music\s*)?(?:video|audio|lyrics?)|lyric\s*video|remaster(?:ed)?(?:\s*\d{2,4})?|explicit)\s*$",
    )
    .unwrap()
});
static ARTIST_TOPIC_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?i)\s*-\s*topic\s*$").unwrap());
static ARTIST_SPLIT_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?i)\s+(?:feat\.?|ft\.?|featuring)\s+|\s*[,&×]\s*").unwrap());
static BRACKETED_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\([^)]*\)|\[[^\]]*\]|\{[^}]*\}").unwrap());
static COLLAPSE_SPACES_RE: Lazy<Regex> = Lazy::new(|| Regex::new(r"\s+").unwrap());

// Lightweight TTML (<p begin="..." end="..."><span begin="..." end="...">word</span></p>) regexes
static TTML_TIMING_ATTR_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(?i)itunes:timing\s*=\s*"([^"]+)""#).unwrap());
static TTML_P_BLOCK_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(?is)<p\b([^>]*)>(.*?)</p>"#).unwrap());
static TTML_SPAN_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(?is)<span\b([^>]*)>(.*?)</span>"#).unwrap());
static TTML_BEGIN_ATTR_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(?i)\bbegin\s*=\s*"([^"]+)""#).unwrap());
static TTML_END_ATTR_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(?i)\bend\s*=\s*"([^"]+)""#).unwrap());
static TTML_ROLE_ATTR_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(?i)\bttm:role\s*=\s*"([^"]+)""#).unwrap());
static ANY_XML_TAG_RE: Lazy<Regex> = Lazy::new(|| Regex::new(r"<[^>]+>").unwrap());

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum LyricSyncKind {
    WordByWord,
    LineByLine,
    Static,
}

impl LyricSyncKind {
    pub fn priority_rank(self) -> u8 {
        match self {
            LyricSyncKind::WordByWord => 1,
            LyricSyncKind::LineByLine => 2,
            LyricSyncKind::Static => 3,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, uniffi::Enum)]
pub enum LyricSourceProvider {
    Unheard,
    LyricsPlus,
    Lrclib,
    YoutubeMusic,
}

impl LyricSourceProvider {
    pub fn tie_breaker_rank(self) -> u8 {
        match self {
            LyricSourceProvider::Unheard => 1,
            LyricSourceProvider::LyricsPlus => 2,
            LyricSourceProvider::Lrclib => 3,
            LyricSourceProvider::YoutubeMusic => 4,
        }
    }

    pub fn display_name(self) -> &'static str {
        match self {
            LyricSourceProvider::Unheard => "Unheard Lyrics",
            LyricSourceProvider::LyricsPlus => "LyricsPlus",
            LyricSourceProvider::Lrclib => "LRCLIB",
            LyricSourceProvider::YoutubeMusic => "YouTube Music",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct LyricDocument {
    pub id: String,
    pub track_id: String,
    pub title: String,
    pub artist: String,
    pub provider: LyricSourceProvider,
    pub provider_name: String,
    pub sync_kind: LyricSyncKind,
    pub format: String,
    pub raw_content: String,
    pub author_username: Option<String>,
    pub author_avatar_url: Option<String>,
    pub votes_count: u32,
    pub user_voted: bool,
    pub parsed: ParsedLyrics,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct LyricsBundle {
    pub track_id: String,
    pub primary: Option<LyricDocument>,
    pub alternatives: Vec<LyricDocument>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct VoteResult {
    pub voted: bool,
    pub votes_count: u32,
}

// ============================================================================
// In-Memory RAM Lyrics Bundle Cache (by video_id)
// ============================================================================

#[derive(Default)]
struct LyricsRamCache {
    map: HashMap<String, LyricsBundle>,
    order: VecDeque<String>,
}

impl LyricsRamCache {
    fn get(&self, track_id: &str) -> Option<LyricsBundle> {
        self.map.get(track_id).cloned()
    }

    fn insert(&mut self, track_id: String, bundle: LyricsBundle) {
        if self.map.contains_key(&track_id) {
            self.order.retain(|k| k != &track_id);
        } else if self.map.len() >= LYRICS_CACHE_MAX_ENTRIES {
            if let Some(oldest) = self.order.pop_front() {
                self.map.remove(&oldest);
            }
        }
        self.order.push_back(track_id.clone());
        self.map.insert(track_id, bundle);
    }

    fn invalidate_all(&mut self) {
        self.map.clear();
        self.order.clear();
    }
}

static LYRICS_RAM_CACHE: OnceLock<Mutex<LyricsRamCache>> = OnceLock::new();

fn lyrics_cache_lock() -> &'static Mutex<LyricsRamCache> {
    LYRICS_RAM_CACHE.get_or_init(|| Mutex::new(LyricsRamCache::default()))
}

#[uniffi::export]
pub fn clear_lyrics_cache() {
    if let Ok(mut c) = lyrics_cache_lock().lock() {
        c.invalidate_all();
    }
}

// ============================================================================
// 1. Smart Track Metadata Normalizer
// ============================================================================

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CleanedTrackMeta {
    pub raw_title: String,
    pub raw_artist: String,
    pub clean_title: String,
    pub clean_artist: String,
    pub primary_artist: String,
    pub clean_album: Option<String>,
    pub duration_secs: u32,
}

pub fn clean_track_metadata(
    title: &str,
    artist: &str,
    album: Option<&str>,
    duration_secs: u32,
) -> CleanedTrackMeta {
    let raw_title = title.trim().to_string();
    let raw_artist = artist.trim().to_string();

    let mut t = NOISY_TITLE_TAG_RE.replace_all(&raw_title, " ").to_string();
    t = TRAILING_DASH_SUFFIX_RE.replace_all(&t, "").to_string();
    t = TRAILING_FEAT_RE.replace_all(&t, "").to_string();
    t = COLLAPSE_SPACES_RE.replace_all(t.trim(), " ").to_string();
    if t.is_empty() {
        t = raw_title.clone();
    }

    let mut a = ARTIST_TOPIC_RE.replace_all(&raw_artist, "").to_string();
    a = NOISY_TITLE_TAG_RE.replace_all(&a, " ").to_string();
    a = COLLAPSE_SPACES_RE.replace_all(a.trim(), " ").to_string();
    if a.is_empty() {
        a = raw_artist.clone();
    }

    let primary_artist = ARTIST_SPLIT_RE
        .split(&a)
        .next()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(a.as_str())
        .to_string();

    let clean_album = album
        .map(|alb| {
            let stripped = NOISY_TITLE_TAG_RE.replace_all(alb.trim(), " ");
            COLLAPSE_SPACES_RE.replace_all(stripped.trim(), " ").to_string()
        })
        .filter(|s| !s.is_empty());

    CleanedTrackMeta {
        raw_title,
        raw_artist,
        clean_title: t,
        clean_artist: a,
        primary_artist,
        clean_album,
        duration_secs,
    }
}

/// Latin letter without its accent, so "Sadráck" and "SADRACK" compare equal.
fn fold_accent(c: char) -> char {
    match c {
        'á' | 'à' | 'â' | 'ä' | 'ã' | 'å' | 'ā' | 'ă' | 'ą' => 'a',
        'é' | 'è' | 'ê' | 'ë' | 'ē' | 'ė' | 'ę' | 'ě' => 'e',
        'í' | 'ì' | 'î' | 'ï' | 'ī' | 'ı' => 'i',
        'ó' | 'ò' | 'ô' | 'ö' | 'õ' | 'ø' | 'ō' | 'ő' => 'o',
        'ú' | 'ù' | 'û' | 'ü' | 'ū' | 'ů' | 'ű' => 'u',
        'ñ' | 'ń' | 'ň' => 'n',
        'ç' | 'ć' | 'č' => 'c',
        'š' | 'ś' | 'ş' | 'ș' => 's',
        'ž' | 'ź' | 'ż' => 'z',
        'ý' | 'ÿ' => 'y',
        'ğ' => 'g',
        'ł' => 'l',
        'ř' => 'r',
        'ё' => 'е',
        _ => c,
    }
}

fn normalize_for_match(s: &str) -> String {
    s.to_lowercase()
        .chars()
        .filter(|c| !('\u{0300}'..='\u{036f}').contains(c))
        .map(fold_accent)
        .filter(|c| c.is_alphanumeric() || c.is_whitespace())
        .collect::<String>()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}

/// Song name without version notes: "MENTIROSA (Extended Version)" gives "MENTIROSA".
fn base_title(title: &str) -> String {
    let stripped = BRACKETED_RE.replace_all(title, " ");
    let collapsed = COLLAPSE_SPACES_RE.replace_all(stripped.trim(), " ").to_string();
    if collapsed.is_empty() {
        title.trim().to_string()
    } else {
        collapsed
    }
}

fn contains_words(haystack: &str, needle: &str) -> bool {
    format!(" {} ", haystack).contains(&format!(" {} ", needle))
}

/// How well an uploaded lyric fits the song: 0 is the same title, 1 a title inside the other.
fn lyric_match_rank(row: &RawLyricRow, title: &str, artist: &str) -> Option<u8> {
    let want_artist = normalize_for_match(artist);
    let row_artist = normalize_for_match(&row.artist);
    let artist_ok = want_artist.is_empty()
        || row_artist.is_empty()
        || contains_words(&row_artist, &want_artist)
        || contains_words(&want_artist, &row_artist);
    if !artist_ok {
        return None;
    }
    let want = normalize_for_match(&base_title(title));
    let have = normalize_for_match(&base_title(&row.title));
    if want.is_empty() || have.is_empty() {
        None
    } else if want == have {
        Some(0)
    } else if contains_words(&want, &have) || contains_words(&have, &want) {
        Some(1)
    } else {
        None
    }
}

fn classify_parsed_sync_kind(parsed: &ParsedLyrics) -> Option<LyricSyncKind> {
    if parsed.lines.is_empty() || !parsed.lines.iter().any(|l| !l.text.trim().is_empty()) {
        return None;
    }
    if parsed.is_word_synced && parsed.lines.iter().any(|l| !l.words.is_empty()) {
        Some(LyricSyncKind::WordByWord)
    } else if parsed.is_synced {
        Some(LyricSyncKind::LineByLine)
    } else {
        Some(LyricSyncKind::Static)
    }
}

// ============================================================================
// 2A. Provider 1: Unheard Lyrics Worker (Sync & Async)
// ============================================================================

#[derive(Debug, Deserialize)]
struct LyricsListResponse {
    lyrics: Option<Vec<RawLyricRow>>,
}

#[derive(Debug, Clone, Deserialize)]
struct RawLyricRow {
    id: String,
    track_id: String,
    title: String,
    artist: String,
    #[serde(default = "default_format")]
    format: String,
    content: String,
    username: Option<String>,
    avatar_url: Option<String>,
    #[serde(default)]
    votes_count: u32,
    #[serde(default)]
    user_voted: bool,
}

fn default_format() -> String {
    "lrc".to_string()
}

#[derive(Debug, Deserialize)]
struct RawVoteResponse {
    voted: bool,
    votes_count: u32,
}

fn row_to_document(row: RawLyricRow) -> Option<LyricDocument> {
    let parsed = parse_lrc(row.content.clone());
    let sync_kind = classify_parsed_sync_kind(&parsed)?;
    Some(LyricDocument {
        id: row.id,
        track_id: row.track_id,
        title: row.title,
        artist: row.artist,
        provider: LyricSourceProvider::Unheard,
        provider_name: LyricSourceProvider::Unheard.display_name().to_string(),
        sync_kind,
        format: row.format,
        raw_content: row.content,
        author_username: row.username,
        author_avatar_url: row.avatar_url,
        votes_count: row.votes_count,
        user_voted: row.user_voted,
        parsed,
    })
}

async fn query_unheard_endpoint_async(
    client: &reqwest::Client,
    url: &str,
    bearer: Option<&str>,
) -> Option<Vec<RawLyricRow>> {
    let mut req = client.get(url).header("Accept", "application/json");
    if let Some(tok) = bearer {
        req = req.header("Authorization", format!("Bearer {}", tok));
    }
    let resp = req.send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let parsed: LyricsListResponse = resp.json().await.ok()?;
    Some(parsed.lyrics.unwrap_or_default())
}

async fn fetch_unheard_provider_async(
    client: &reqwest::Client,
    base_url: &str,
    track_id: &str,
    meta: &CleanedTrackMeta,
    bearer: Option<&str>,
) -> Option<LyricDocument> {
    let base = base_url.trim_end_matches('/');

    // 1. Exact track_id lookup (highest upvoted version first)
    if !track_id.is_empty() {
        let exact_url = format!("{}/api/lyrics/{}", base, urlencoding::encode(track_id));
        if let Some(rows) = query_unheard_endpoint_async(client, &exact_url, bearer).await {
            if let Some(doc) = rows.into_iter().find_map(row_to_document) {
                return Some(doc);
            }
        }
    }

    // 2. The same song is often on YouTube under several ids, and its lyrics were uploaded for only one
    //    of them. Search by title alone and check the artist here, where accents can be ignored.
    let query = base_title(&meta.clean_title);
    if query.is_empty() {
        return None;
    }
    let search_url = format!("{}/api/lyrics?q={}&sort=votes", base, urlencoding::encode(&query));
    let rows = query_unheard_endpoint_async(client, &search_url, bearer).await?;
    let mut ranked: Vec<(u8, RawLyricRow)> = rows
        .into_iter()
        .filter_map(|row| {
            lyric_match_rank(&row, &meta.clean_title, &meta.primary_artist).map(|rank| (rank, row))
        })
        .collect();
    // Stable, so equal matches keep the server's order by votes.
    ranked.sort_by_key(|(rank, _)| *rank);
    ranked.into_iter().find_map(|(_, row)| row_to_document(row))
}

// ============================================================================
// 2B. Provider 2: Better Lyrics / LyricsPlus (JSON Word/Line + Apple TTML)
// ============================================================================

fn unescape_xml_entities(s: &str) -> String {
    s.replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
}

fn parse_ttml_timestamp(raw: &str) -> Option<f64> {
    let trimmed = raw.trim().trim_end_matches('s');
    if trimmed.is_empty() {
        return None;
    }
    let parts: Vec<&str> = trimmed.split(':').collect();
    match parts.len() {
        1 => parts[0].parse::<f64>().ok(),
        2 => {
            let mins = parts[0].parse::<f64>().ok()?;
            let secs = parts[1].parse::<f64>().ok()?;
            Some((mins * 60.0 + secs).max(0.0))
        }
        3 => {
            let hrs = parts[0].parse::<f64>().ok()?;
            let mins = parts[1].parse::<f64>().ok()?;
            let secs = parts[2].parse::<f64>().ok()?;
            Some((hrs * 3600.0 + mins * 60.0 + secs).max(0.0))
        }
        _ => None,
    }
}

/// Parses Apple Music / Better Lyrics TTML XML (`itunes:timing="Word"` or `"Line"`).
pub fn parse_better_lyrics_ttml(ttml: &str) -> Option<ParsedLyrics> {
    if !ttml.contains("<p") {
        return None;
    }
    let timing_mode = TTML_TIMING_ATTR_RE
        .captures(ttml)
        .and_then(|c| c.get(1))
        .map(|m| m.as_str().to_ascii_lowercase())
        .unwrap_or_default();

    let mut lines: Vec<LrcLine> = Vec::new();
    let mut any_word_sync = false;
    let mut any_line_sync = false;

    for p_cap in TTML_P_BLOCK_RE.captures_iter(ttml) {
        let p_attrs = p_cap.get(1).map(|m| m.as_str()).unwrap_or("");
        let p_inner = p_cap.get(2).map(|m| m.as_str()).unwrap_or("");

        let line_begin = TTML_BEGIN_ATTR_RE
            .captures(p_attrs)
            .and_then(|c| c.get(1))
            .and_then(|m| parse_ttml_timestamp(m.as_str()));

        let mut words: Vec<LrcWord> = Vec::new();
        let span_matches: Vec<_> = TTML_SPAN_RE.find_iter(p_inner).collect();
        let span_caps: Vec<_> = TTML_SPAN_RE.captures_iter(p_inner).collect();

        if timing_mode != "line" && !span_caps.is_empty() {
            for idx in 0..span_caps.len() {
                let s_cap = &span_caps[idx];
                let s_match = &span_matches[idx];
                let s_attrs = s_cap.get(1).map(|m| m.as_str()).unwrap_or("");
                let s_body = s_cap.get(2).map(|m| m.as_str()).unwrap_or("");

                // Skip translation/romanization metadata spans inside <p>
                if let Some(role) = TTML_ROLE_ATTR_RE.captures(s_attrs).and_then(|c| c.get(1)) {
                    let r = role.as_str().to_ascii_lowercase();
                    if r.contains("x-translation") || r.contains("x-roman") {
                        continue;
                    }
                }

                let start_opt = TTML_BEGIN_ATTR_RE
                    .captures(s_attrs)
                    .and_then(|c| c.get(1))
                    .and_then(|m| parse_ttml_timestamp(m.as_str()));
                let end_opt = TTML_END_ATTR_RE
                    .captures(s_attrs)
                    .and_then(|c| c.get(1))
                    .and_then(|m| parse_ttml_timestamp(m.as_str()));

                let Some(w_start) = start_opt else {
                    continue;
                };
                let stripped = ANY_XML_TAG_RE.replace_all(s_body, "");
                let clean_word = unescape_xml_entities(&stripped);
                if clean_word.is_empty() {
                    continue;
                }

                // Preserve exact inter-span whitespace so syllable tokens ("e" + "nough") stay joined
                // while separate words ("long" + " " + "e") keep a trailing space!
                let after_span_end = s_match.end();
                let next_span_start = span_matches
                    .get(idx + 1)
                    .map(|nm| nm.start())
                    .unwrap_or(p_inner.len());
                let gap = &p_inner[after_span_end..next_span_start];
                let has_space_after = gap.chars().any(char::is_whitespace);

                let token_text = if has_space_after && !clean_word.ends_with(' ') {
                    format!("{} ", clean_word)
                } else {
                    clean_word
                };

                let w_end = end_opt
                    .filter(|&e| e > w_start)
                    .unwrap_or(w_start + 0.35);

                words.push(LrcWord {
                    start_time_sec: w_start,
                    end_time_sec: w_end,
                    time_tag: format_time_tag(w_start, true),
                    text: token_text,
                });
            }
        }

        let full_line_text = if !words.is_empty() {
            words.iter().map(|w| w.text.as_str()).collect::<String>().trim().to_string()
        } else {
            let stripped = ANY_XML_TAG_RE.replace_all(p_inner, "");
            COLLAPSE_SPACES_RE
                .replace_all(unescape_xml_entities(&stripped).trim(), " ")
                .to_string()
        };

        if full_line_text.is_empty() {
            continue;
        }

        let effective_time = line_begin.or_else(|| words.first().map(|w| w.start_time_sec));
        if !words.is_empty() {
            any_word_sync = true;
            any_line_sync = true;
        } else if effective_time.is_some() {
            any_line_sync = true;
        }

        lines.push(LrcLine {
            time_sec: effective_time,
            time_tag: effective_time
                .map(|t| format_time_tag(t, false))
                .unwrap_or_default(),
            text: full_line_text,
            words,
        });
    }

    if lines.is_empty() {
        return None;
    }

    Some(ParsedLyrics {
        is_synced: any_line_sync,
        is_word_synced: any_word_sync,
        meta: LrcMetadata {
            title: String::new(),
            artist: String::new(),
            album: String::new(),
            author: "LyricsPlus".to_string(),
            offset_ms: 0,
        },
        lines,
    })
}

fn json_number_as_seconds(v: &Value, is_milliseconds_scale: bool) -> Option<f64> {
    let raw = v
        .as_f64()
        .or_else(|| v.as_str().and_then(|s| s.parse::<f64>().ok()))?;
    if !raw.is_finite() || raw < 0.0 {
        return None;
    }
    if is_milliseconds_scale {
        Some(raw / 1000.0)
    } else {
        Some(raw)
    }
}

/// Parses both LyricsPlus / KPoe v2 JSON (`type: "Word" | "Line"`, `lyrics[].syllabus[]`)
/// AND Better Lyrics JSON (`{"ttml": "<tt ...>"}`).
pub fn parse_lyricsplus_payload(json_val: &Value) -> Option<ParsedLyrics> {
    if let Some(ttml_str) = json_val.get("ttml").and_then(Value::as_str) {
        if let Some(parsed) = parse_better_lyrics_ttml(ttml_str) {
            return Some(parsed);
        }
    }

    let lyrics_arr = json_val.get("lyrics").and_then(Value::as_array)?;
    if lyrics_arr.is_empty() {
        return None;
    }

    let declared_type = json_val
        .get("type")
        .and_then(Value::as_str)
        .unwrap_or("Line")
        .to_ascii_lowercase();
    let wants_word_sync = declared_type == "word" || declared_type == "syllable";

    // Detect whether `time` values are in milliseconds (typical KPoe v2: e.g. 12340)
    let max_time_val = lyrics_arr
        .iter()
        .filter_map(|item| {
            item.get("time")
                .or_else(|| item.get("startTimeMs"))
                .and_then(|v| v.as_f64().or_else(|| v.as_str()?.parse::<f64>().ok()))
        })
        .fold(0.0_f64, f64::max);
    let is_ms = max_time_val > 600.0
        || lyrics_arr
            .iter()
            .any(|i| i.get("startTimeMs").is_some() || i.get("syllabus").is_some());

    let mut lines: Vec<LrcLine> = Vec::new();
    let mut any_word_sync = false;
    let mut any_line_sync = false;

    for item in lyrics_arr {
        let line_start = item
            .get("time")
            .or_else(|| item.get("startTimeMs"))
            .and_then(|v| json_number_as_seconds(v, is_ms));

        let syllabus_arr = item
            .get("syllabus")
            .or_else(|| item.get("words"))
            .or_else(|| item.get("syllables"))
            .and_then(Value::as_array);

        let mut words: Vec<LrcWord> = Vec::new();
        if wants_word_sync {
            if let Some(syls) = syllabus_arr {
                for syl in syls {
                    let raw_text = syl.get("text").and_then(Value::as_str).unwrap_or("");
                    if raw_text.is_empty() {
                        continue;
                    }
                    let Some(w_start) = syl
                        .get("time")
                        .or_else(|| syl.get("startTimeMs"))
                        .and_then(|v| json_number_as_seconds(v, is_ms))
                    else {
                        continue;
                    };
                    let dur_sec = syl
                        .get("duration")
                        .or_else(|| syl.get("durationMs"))
                        .and_then(|v| json_number_as_seconds(v, is_ms))
                        .unwrap_or(0.32)
                        .max(0.05);
                    words.push(LrcWord {
                        start_time_sec: w_start,
                        end_time_sec: w_start + dur_sec,
                        time_tag: format_time_tag(w_start, true),
                        text: raw_text.to_string(),
                    });
                }
            }
        }

        let explicit_text = item
            .get("text")
            .or_else(|| item.get("words").filter(|v| v.is_string()))
            .and_then(Value::as_str)
            .unwrap_or("")
            .trim()
            .to_string();

        let line_text = if !explicit_text.is_empty() {
            explicit_text
        } else if !words.is_empty() {
            words.iter().map(|w| w.text.as_str()).collect::<String>().trim().to_string()
        } else {
            String::new()
        };

        if line_text.is_empty() {
            continue;
        }

        let effective_time = line_start.or_else(|| words.first().map(|w| w.start_time_sec));
        if !words.is_empty() {
            any_word_sync = true;
            any_line_sync = true;
        } else if effective_time.is_some() {
            any_line_sync = true;
        }

        lines.push(LrcLine {
            time_sec: effective_time,
            time_tag: effective_time
                .map(|t| format_time_tag(t, false))
                .unwrap_or_default(),
            text: line_text,
            words,
        });
    }

    if lines.is_empty() {
        return None;
    }

    Some(ParsedLyrics {
        is_synced: any_line_sync,
        is_word_synced: any_word_sync,
        meta: LrcMetadata {
            title: String::new(),
            artist: String::new(),
            album: String::new(),
            author: "LyricsPlus".to_string(),
            offset_ms: 0,
        },
        lines,
    })
}

async fn fetch_lyricsplus_provider_async(
    client: &reqwest::Client,
    track_id: &str,
    meta: &CleanedTrackMeta,
) -> Option<LyricDocument> {
    if meta.clean_title.is_empty() {
        return None;
    }
    let album_str = meta.clean_album.as_deref().unwrap_or("");
    let dur_param = if meta.duration_secs > 0 {
        meta.duration_secs.to_string()
    } else {
        String::new()
    };

    // Query Better Lyrics official endpoint (`boidu.dev`) and LyricsPlus v2 mirror concurrently
    let mut boidu_url = format!(
        "{}?s={}&a={}",
        BETTER_LYRICS_API_URL,
        urlencoding::encode(&meta.clean_title),
        urlencoding::encode(&meta.primary_artist)
    );
    if !album_str.is_empty() {
        boidu_url.push_str(&format!("&al={}", urlencoding::encode(album_str)));
    }
    if !dur_param.is_empty() {
        boidu_url.push_str(&format!("&d={}", dur_param));
    }

    let mut lp_url = format!(
        "{}?title={}&artist={}",
        LYRICSPLUS_API_URL,
        urlencoding::encode(&meta.clean_title),
        urlencoding::encode(&meta.primary_artist)
    );
    if !album_str.is_empty() {
        lp_url.push_str(&format!("&album={}", urlencoding::encode(album_str)));
    }
    if !dur_param.is_empty() {
        lp_url.push_str(&format!("&duration={}", dur_param));
    }

    async fn try_endpoint(client: &reqwest::Client, url: &str) -> Option<ParsedLyrics> {
        let resp = client
            .get(url)
            .header("Accept", "application/json")
            .send()
            .await
            .ok()?;
        if !resp.status().is_success() {
            return None;
        }
        let val: Value = resp.json().await.ok()?;
        parse_lyricsplus_payload(&val)
    }

    let (boidu_res, lp_res) = tokio::join!(
        try_endpoint(client, &boidu_url),
        try_endpoint(client, &lp_url),
    );

    // Pick whichever mirror returned the higher sync level (WordByWord > LineByLine > Static)
    let best_parsed = match (boidu_res, lp_res) {
        (Some(a), Some(b)) => {
            let rank_a = classify_parsed_sync_kind(&a).map(|k| k.priority_rank()).unwrap_or(9);
            let rank_b = classify_parsed_sync_kind(&b).map(|k| k.priority_rank()).unwrap_or(9);
            if rank_a <= rank_b { Some(a) } else { Some(b) }
        }
        (Some(a), None) => Some(a),
        (None, Some(b)) => Some(b),
        (None, None) => None,
    }?;

    let sync_kind = classify_parsed_sync_kind(&best_parsed)?;
    Some(LyricDocument {
        id: format!("lp-{}", track_id),
        track_id: track_id.to_string(),
        title: meta.clean_title.clone(),
        artist: meta.clean_artist.clone(),
        provider: LyricSourceProvider::LyricsPlus,
        provider_name: LyricSourceProvider::LyricsPlus.display_name().to_string(),
        sync_kind,
        format: "lyricsplus".to_string(),
        raw_content: String::new(),
        author_username: None,
        author_avatar_url: None,
        votes_count: 0,
        user_voted: false,
        parsed: best_parsed,
    })
}

// ============================================================================
// 2C. Provider 3: LRCLIB (/api/get + /api/search fallback)
// ============================================================================

#[derive(Debug, Deserialize)]
struct LrclibRecord {
    id: Option<u64>,
    #[serde(rename = "trackName")]
    track_name: Option<String>,
    #[serde(rename = "artistName")]
    artist_name: Option<String>,
    duration: Option<f64>,
    #[serde(default)]
    instrumental: bool,
    #[serde(rename = "syncedLyrics")]
    synced_lyrics: Option<String>,
    #[serde(rename = "plainLyrics")]
    plain_lyrics: Option<String>,
}

pub fn parse_lrclib_json_value(
    val: &Value,
    track_id: &str,
    fallback_title: &str,
    fallback_artist: &str,
) -> Option<LyricDocument> {
    let rec: LrclibRecord = serde_json::from_value(val.clone()).ok()?;
    lrclib_record_to_document(rec, track_id, fallback_title, fallback_artist)
}

fn lrclib_record_to_document(
    rec: LrclibRecord,
    track_id: &str,
    fallback_title: &str,
    fallback_artist: &str,
) -> Option<LyricDocument> {
    if rec.instrumental {
        return None;
    }
    let raw_lrc = rec
        .synced_lyrics
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .or_else(|| {
            rec.plain_lyrics
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
        })?;

    let parsed = parse_lrc(raw_lrc.to_string());
    let sync_kind = classify_parsed_sync_kind(&parsed)?;
    Some(LyricDocument {
        id: format!("lrclib-{}", rec.id.unwrap_or(0)),
        track_id: track_id.to_string(),
        title: rec.track_name.unwrap_or_else(|| fallback_title.to_string()),
        artist: rec.artist_name.unwrap_or_else(|| fallback_artist.to_string()),
        provider: LyricSourceProvider::Lrclib,
        provider_name: LyricSourceProvider::Lrclib.display_name().to_string(),
        sync_kind,
        format: "lrc".to_string(),
        raw_content: raw_lrc.to_string(),
        author_username: None,
        author_avatar_url: None,
        votes_count: 0,
        user_voted: false,
        parsed,
    })
}

async fn fetch_lrclib_provider_async(
    client: &reqwest::Client,
    track_id: &str,
    meta: &CleanedTrackMeta,
) -> Option<LyricDocument> {
    if meta.clean_title.is_empty() {
        return None;
    }

    let mut get_url = format!(
        "{}/get?track_name={}&artist_name={}",
        LRCLIB_BASE_URL,
        urlencoding::encode(&meta.clean_title),
        urlencoding::encode(&meta.primary_artist)
    );
    if let Some(ref alb) = meta.clean_album {
        get_url.push_str(&format!("&album_name={}", urlencoding::encode(alb)));
    }
    if meta.duration_secs > 0 {
        get_url.push_str(&format!("&duration={}", meta.duration_secs));
    }

    if let Ok(resp) = client
        .get(&get_url)
        .header("Accept", "application/json")
        .send()
        .await
    {
        if resp.status().is_success() {
            if let Ok(rec) = resp.json::<LrclibRecord>().await {
                if let Some(doc) = lrclib_record_to_document(
                    rec,
                    track_id,
                    &meta.clean_title,
                    &meta.clean_artist,
                ) {
                    return Some(doc);
                }
            }
        }
    }

    // Fallback to /api/search filtered strictly by duration tolerance (±8s) to reject wrong covers
    let search_url = format!(
        "{}/search?track_name={}&artist_name={}",
        LRCLIB_BASE_URL,
        urlencoding::encode(&meta.clean_title),
        urlencoding::encode(&meta.primary_artist)
    );
    let resp = client
        .get(&search_url)
        .header("Accept", "application/json")
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let rows: Vec<LrclibRecord> = resp.json().await.ok()?;
    let mut best_doc: Option<LyricDocument> = None;

    for rec in rows {
        if meta.duration_secs > 0 {
            if let Some(d) = rec.duration {
                if (d - (meta.duration_secs as f64)).abs() > 8.5 {
                    continue;
                }
            }
        }
        if let Some(doc) =
            lrclib_record_to_document(rec, track_id, &meta.clean_title, &meta.clean_artist)
        {
            let replace = match &best_doc {
                None => true,
                Some(prev) => doc.sync_kind.priority_rank() < prev.sync_kind.priority_rank(),
            };
            if replace {
                best_doc = Some(doc);
            }
            if best_doc
                .as_ref()
                .map(|d| d.sync_kind == LyricSyncKind::WordByWord)
                .unwrap_or(false)
            {
                break;
            }
        }
    }

    best_doc
}

// ============================================================================
// 2D. Provider 4: YouTube Music Native Lyrics (InnerTube MPLYt_...)
// ============================================================================

async fn fetch_ytm_provider_async(
    client: &reqwest::Client,
    track_id: &str,
    meta: &CleanedTrackMeta,
    cookie: Option<&str>,
) -> Option<LyricDocument> {
    let parsed = fetch_ytm_native_lyrics_async(client, track_id, cookie).await?;
    let sync_kind = classify_parsed_sync_kind(&parsed)?;
    Some(LyricDocument {
        id: format!("ytm-{}", track_id),
        track_id: track_id.to_string(),
        title: meta.clean_title.clone(),
        artist: meta.clean_artist.clone(),
        provider: LyricSourceProvider::YoutubeMusic,
        provider_name: LyricSourceProvider::YoutubeMusic.display_name().to_string(),
        sync_kind,
        format: "ytm".to_string(),
        raw_content: String::new(),
        author_username: None,
        author_avatar_url: None,
        votes_count: 0,
        user_voted: false,
        parsed,
    })
}

// ============================================================================
// 3. Strict Better-Lyrics Priority Engine & UniFFI Exports
// ============================================================================

/// Orders candidate documents strictly by:
/// 1) Sync capability (`WordByWord` > `LineByLine` > `Static`)
/// 2) Tie-breaker (`Unheard` > `LyricsPlus` > `LRCLIB` > `YouTube Music`)
pub fn rank_and_bundle_lyrics(track_id: &str, mut candidates: Vec<LyricDocument>) -> LyricsBundle {
    candidates.retain(|doc| {
        !doc.parsed.lines.is_empty() && doc.parsed.lines.iter().any(|l| !l.text.trim().is_empty())
    });

    candidates.sort_by(|a, b| {
        a.sync_kind
            .priority_rank()
            .cmp(&b.sync_kind.priority_rank())
            .then_with(|| {
                a.provider
                    .tie_breaker_rank()
                    .cmp(&b.provider.tie_breaker_rank())
            })
    });

    // Keep at most one best candidate per provider
    let mut seen_providers = Vec::new();
    let mut deduped = Vec::new();
    for doc in candidates {
        if !seen_providers.contains(&doc.provider) {
            seen_providers.push(doc.provider);
            deduped.push(doc);
        }
    }

    let primary = deduped.first().cloned();
    LyricsBundle {
        track_id: track_id.to_string(),
        primary,
        alternatives: deduped,
    }
}

/// Queries Unheard Lyrics, Better Lyrics / LyricsPlus, LRCLIB, and YouTube Music in parallel
/// (`tokio::join!` with 3.5s per-provider timeout) and caches the prioritized `LyricsBundle` in RAM.
#[uniffi::export]
pub fn fetch_lyrics_bundle(
    track_id: String,
    title: String,
    artist: String,
    album: Option<String>,
    duration_seconds: u32,
    unheard_token: Option<String>,
    ytm_cookie: Option<String>,
) -> Result<LyricsBundle, CoreError> {
    let clean_id = track_id.trim().to_string();
    if !clean_id.is_empty() {
        if let Ok(cache) = lyrics_cache_lock().lock() {
            if let Some(hit) = cache.get(&clean_id) {
                return Ok(hit);
            }
        }
    }

    let meta = clean_track_metadata(&title, &artist, album.as_deref(), duration_seconds);
    let bearer = unheard_token
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .and_then(|s| normalize_unheard_token(s).ok());
    let clean_cookie = ytm_cookie
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty());

    let async_client = shared_async_http_client()?;
    let runtime = shared_tokio_runtime()?;
    let per_provider_timeout = Duration::from_millis(LYRICS_PROVIDER_TIMEOUT_MS);

    let candidates = runtime.block_on(async {
        let (unheard_res, lp_res, lrclib_res, ytm_res) = tokio::join!(
            tokio::time::timeout(
                per_provider_timeout,
                fetch_unheard_provider_async(
                    async_client,
                    UNHEARD_API_BASE,
                    &clean_id,
                    &meta,
                    bearer.as_deref()
                )
            ),
            tokio::time::timeout(
                per_provider_timeout,
                fetch_lyricsplus_provider_async(async_client, &clean_id, &meta)
            ),
            tokio::time::timeout(
                per_provider_timeout,
                fetch_lrclib_provider_async(async_client, &clean_id, &meta)
            ),
            tokio::time::timeout(
                per_provider_timeout,
                fetch_ytm_provider_async(async_client, &clean_id, &meta, clean_cookie)
            ),
        );

        let mut list = Vec::with_capacity(4);
        if let Ok(Some(d)) = unheard_res {
            list.push(d);
        }
        if let Ok(Some(d)) = lp_res {
            list.push(d);
        }
        if let Ok(Some(d)) = lrclib_res {
            list.push(d);
        }
        if let Ok(Some(d)) = ytm_res {
            list.push(d);
        }
        list
    });

    let bundle = rank_and_bundle_lyrics(&clean_id, candidates);
    if !clean_id.is_empty() && bundle.primary.is_some() {
        if let Ok(mut cache) = lyrics_cache_lock().lock() {
            cache.insert(clean_id, bundle.clone());
        }
    }
    Ok(bundle)
}

#[cfg(test)]
pub(crate) fn fetch_lyrics_with_base(
    base_url: &str,
    track_id: String,
    title: String,
    artist: String,
    unheard_token: Option<String>,
) -> Result<Option<LyricDocument>, CoreError> {
    let meta = clean_track_metadata(&title, &artist, None, 0);
    let bearer = unheard_token.as_deref().and_then(|s| normalize_unheard_token(s).ok());
    let client = shared_async_http_client()?;
    Ok(shared_tokio_runtime()?.block_on(fetch_unheard_provider_async(
        client,
        base_url,
        track_id.trim(),
        &meta,
        bearer.as_deref(),
    )))
}

pub(crate) fn toggle_lyric_vote_with_base(
    base_url: &str,
    lyric_id: String,
    unheard_token: String,
) -> Result<VoteResult, CoreError> {
    let clean_id = lyric_id.trim();
    if clean_id.is_empty() {
        return Err(CoreError::InvalidInput {
            reason: "Lyric ID cannot be empty".to_string(),
        });
    }
    let normalized_token = normalize_unheard_token(&unheard_token)?;
    let client = build_http_client(12)?;
    let url = format!(
        "{}/api/lyrics/{}/vote",
        base_url.trim_end_matches('/'),
        urlencoding::encode(clean_id)
    );

    let resp = client
        .post(url)
        .header("Authorization", format!("Bearer {}", normalized_token))
        .header("Accept", "application/json")
        .send()
        .map_err(|e| CoreError::Network {
            reason: e.to_string(),
        })?;

    let status = resp.status().as_u16();
    let body = resp.text().map_err(|e| CoreError::Network {
        reason: e.to_string(),
    })?;

    match status {
        200..=299 => {
            let parsed: RawVoteResponse =
                serde_json::from_str(&body).map_err(|e| CoreError::Parse {
                    reason: format!("Invalid vote JSON: {}", e),
                })?;
            clear_lyrics_cache();
            Ok(VoteResult {
                voted: parsed.voted,
                votes_count: parsed.votes_count,
            })
        }
        401 | 403 => Err(CoreError::Unauthorized {
            reason: "Invalid Unheard token for voting".to_string(),
        }),
        404 => Err(CoreError::NotFound {
            reason: "Lyric not found".to_string(),
        }),
        _ => Err(CoreError::Api {
            status,
            reason: format!("Vote request failed ({})", status),
        }),
    }
}

#[uniffi::export]
pub fn fetch_lyrics(
    track_id: String,
    title: String,
    artist: String,
    unheard_token: Option<String>,
) -> Result<Option<LyricDocument>, CoreError> {
    let bundle = fetch_lyrics_bundle(
        track_id,
        title,
        artist,
        None,
        0,
        unheard_token,
        None,
    )?;
    Ok(bundle.primary)
}

#[uniffi::export]
pub fn toggle_lyric_vote(lyric_id: String, unheard_token: String) -> Result<VoteResult, CoreError> {
    toggle_lyric_vote_with_base(UNHEARD_API_BASE, lyric_id, unheard_token)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use std::io::{Read, Write};
    use std::net::TcpListener;
    use std::thread;

    fn spawn_sequence_server(responses: Vec<(&'static str, &'static str)>) -> String {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        thread::spawn(move || {
            for (status, body) in responses {
                if let Ok((mut stream, _)) = listener.accept() {
                    let mut buf = [0u8; 2048];
                    let _ = stream.read(&mut buf);
                    let reply = format!(
                        "HTTP/1.1 {}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                        status,
                        body.len(),
                        body
                    );
                    let _ = stream.write_all(reply.as_bytes());
                }
            }
        });
        format!("http://{}", addr)
    }

    #[test]
    fn cleans_noisy_youtube_metadata_tags() {
        let cleaned = clean_track_metadata(
            "Blinding Lights (Official Video) [Explicit] feat. Rosalia",
            "The Weeknd - Topic",
            Some("After Hours (Deluxe) [Explicit]"),
            200,
        );
        assert_eq!(cleaned.clean_title, "Blinding Lights");
        assert_eq!(cleaned.clean_artist, "The Weeknd");
        assert_eq!(cleaned.primary_artist, "The Weeknd");
        assert_eq!(cleaned.clean_album.as_deref(), Some("After Hours (Deluxe)"));
    }

    #[test]
    fn parses_lyricsplus_word_syllabus_ttml_and_lrclib_payloads() {
        // 1. LyricsPlus KPoe v2 JSON word/syllable format
        let lp_json = json!({
            "type": "Word",
            "lyrics": [
                {
                    "time": 12000,
                    "duration": 2100,
                    "text": "Enough now",
                    "syllabus": [
                        { "time": 12000, "duration": 400, "text": "E" },
                        { "time": 12400, "duration": 700, "text": "nough " },
                        { "time": 13100, "duration": 1000, "text": "now" }
                    ]
                }
            ]
        });
        let parsed_lp = parse_lyricsplus_payload(&lp_json).expect("parse LyricsPlus JSON");
        assert!(parsed_lp.is_synced);
        assert!(parsed_lp.is_word_synced);
        assert_eq!(parsed_lp.lines.len(), 1);
        assert_eq!(parsed_lp.lines[0].words.len(), 3);
        assert_eq!(parsed_lp.lines[0].words[0].text, "E");
        assert_eq!(parsed_lp.lines[0].words[1].text, "nough ");
        assert!((parsed_lp.lines[0].words[0].start_time_sec - 12.0).abs() < 0.001);

        // 2. Better Lyrics Apple TTML word-by-word format
        let ttml_json = json!({
            "ttml": r#"<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word"><body><div><p begin="27.395" end="28.960"><span begin="27.395" end="27.740">I've</span> <span begin="27.740" end="28.100">e</span><span begin="28.100" end="28.960">nough</span></p></div></body></tt>"#
        });
        let parsed_ttml = parse_lyricsplus_payload(&ttml_json).expect("parse Better Lyrics TTML");
        assert!(parsed_ttml.is_word_synced);
        assert_eq!(parsed_ttml.lines[0].words.len(), 3);
        assert_eq!(parsed_ttml.lines[0].words[0].text, "I've ");
        assert_eq!(parsed_ttml.lines[0].words[1].text, "e");
        assert_eq!(parsed_ttml.lines[0].words[2].text, "nough");

        // 3. LRCLIB synced & enhanced LRC format
        let lrclib_val = json!({
            "id": 390,
            "trackName": "Blinding Lights",
            "artistName": "The Weeknd",
            "duration": 200.0,
            "instrumental": false,
            "syncedLyrics": "[00:27.39] I been tryna call\n[00:30.18] I've been on my own",
            "plainLyrics": "I been tryna call\nI've been on my own"
        });
        let lrclib_doc = parse_lrclib_json_value(&lrclib_val, "4NRXx6U8ABQ", "Blinding Lights", "The Weeknd")
            .expect("parse LRCLIB");
        assert_eq!(lrclib_doc.provider, LyricSourceProvider::Lrclib);
        assert_eq!(lrclib_doc.sync_kind, LyricSyncKind::LineByLine);
        assert_eq!(lrclib_doc.parsed.lines.len(), 2);
    }

    #[test]
    fn enforces_strict_priority_word_gt_line_gt_static_and_unheard_tiebreaker() {
        let mk_doc = |provider: LyricSourceProvider, sync_kind: LyricSyncKind, lrc: &str| {
            let parsed = parse_lrc(lrc.to_string());
            LyricDocument {
                id: format!("{:?}-{:?}", provider, sync_kind),
                track_id: "track123456".to_string(),
                title: "Song".to_string(),
                artist: "Artist".to_string(),
                provider,
                provider_name: provider.display_name().to_string(),
                sync_kind,
                format: "lrc".to_string(),
                raw_content: lrc.to_string(),
                author_username: None,
                author_avatar_url: None,
                votes_count: 0,
                user_voted: false,
                parsed,
            }
        };

        // Case A: Unheard has LineByLine, LyricsPlus has WordByWord -> WordByWord MUST win!
        let bundle_a = rank_and_bundle_lyrics(
            "track123456",
            vec![
                mk_doc(LyricSourceProvider::Unheard, LyricSyncKind::LineByLine, "[00:01.00] Uno"),
                mk_doc(
                    LyricSourceProvider::LyricsPlus,
                    LyricSyncKind::WordByWord,
                    "[00:01.00] <00:01.00>Uno <00:01.50>dos",
                ),
                mk_doc(LyricSourceProvider::YoutubeMusic, LyricSyncKind::Static, "Uno dos"),
            ],
        );
        assert_eq!(
            bundle_a.primary.as_ref().unwrap().provider,
            LyricSourceProvider::LyricsPlus
        );
        assert_eq!(
            bundle_a.primary.as_ref().unwrap().sync_kind,
            LyricSyncKind::WordByWord
        );
        assert_eq!(bundle_a.alternatives.len(), 3);

        // Case B: Tie at WordByWord between LyricsPlus, LRCLIB, and Unheard -> Unheard MUST win first!
        let bundle_b = rank_and_bundle_lyrics(
            "track123456",
            vec![
                mk_doc(
                    LyricSourceProvider::Lrclib,
                    LyricSyncKind::WordByWord,
                    "[00:01.00] <00:01.00>A <00:01.50>B",
                ),
                mk_doc(
                    LyricSourceProvider::LyricsPlus,
                    LyricSyncKind::WordByWord,
                    "[00:01.00] <00:01.00>A <00:01.50>B",
                ),
                mk_doc(
                    LyricSourceProvider::Unheard,
                    LyricSyncKind::WordByWord,
                    "[00:01.00] <00:01.00>A <00:01.50>B",
                ),
            ],
        );
        let ordered_providers: Vec<LyricSourceProvider> =
            bundle_b.alternatives.iter().map(|d| d.provider).collect();
        assert_eq!(
            ordered_providers,
            vec![
                LyricSourceProvider::Unheard,
                LyricSourceProvider::LyricsPlus,
                LyricSourceProvider::Lrclib,
            ]
        );
        assert_eq!(
            bundle_b.primary.as_ref().unwrap().provider,
            LyricSourceProvider::Unheard
        );
    }

    #[test]
    fn fetches_exact_track_lyrics_and_parses_word_by_word() {
        let base = spawn_sequence_server(vec![(
            "200 OK",
            r#"{"track_id":"abc12345678","lyrics":[{"id":"lyr-1","track_id":"abc12345678","title":"Luz","artist":"Unheard","format":"lrc","content":"[00:01.00] <00:01.00>Hola <00:01.50>mundo","username":"chose","avatar_url":null,"votes_count":7,"user_voted":true}]}"#,
        )]);

        let doc = fetch_lyrics_with_base(
            &base,
            "abc12345678".into(),
            "Luz".into(),
            "Unheard".into(),
            Some("UNH-ABCD-2345".into()),
        )
        .unwrap()
        .expect("should find lyric");

        assert_eq!(doc.id, "lyr-1");
        assert_eq!(doc.provider, LyricSourceProvider::Unheard);
        assert_eq!(doc.sync_kind, LyricSyncKind::WordByWord);
        assert_eq!(doc.votes_count, 7);
        assert!(doc.user_voted);
        assert!(doc.parsed.is_synced);
        assert!(doc.parsed.is_word_synced);
        assert_eq!(doc.parsed.lines[0].words.len(), 2);
    }

    #[test]
    fn falls_back_to_query_search_when_exact_track_id_has_no_lyrics() {
        let base = spawn_sequence_server(vec![
            ("200 OK", r#"{"track_id":"missing1234","lyrics":[]}"#),
            (
                "200 OK",
                r#"{"lyrics":[{"id":"lyr-2","track_id":"other123456","title":"Noche","artist":"Aurora","format":"lrc","content":"[00:04.00] Brilla","username":"melomano","avatar_url":null,"votes_count":3,"user_voted":false}]}"#,
            ),
        ]);

        let doc = fetch_lyrics_with_base(
            &base,
            "missing1234".into(),
            "Noche".into(),
            "Aurora".into(),
            None,
        )
        .unwrap()
        .expect("fallback lyric");

        assert_eq!(doc.id, "lyr-2");
        assert_eq!(doc.sync_kind, LyricSyncKind::LineByLine);
        assert_eq!(doc.parsed.lines[0].text, "Brilla");
    }

    #[test]
    fn finds_lyrics_uploaded_for_another_video_of_the_same_song() {
        const ROWS: &str = r#"{"lyrics":[
            {"id":"other-artist","track_id":"a1234567890","title":"Mentirosa","artist":"Otro","content":"[00:01.00] no"},
            {"id":"longer","track_id":"b1234567890","title":"Mentirosa de Noche","artist":"Sadráck","content":"[00:01.00] no"},
            {"id":"right","track_id":"dhkcpVXCazY","title":"Mentirosa","artist":"Sadráck","content":"[00:01.00] si"}]}"#;
        for (title, artist) in [
            ("MENTIROSA (Extended Version)", "SADRACK"),
            ("Mentirosa", "Sadráck, Alguien Más"),
            ("mentirosa", "Sadra\u{0301}ck - Topic"),
        ] {
            let base = spawn_sequence_server(vec![("200 OK", r#"{"lyrics":[]}"#), ("200 OK", ROWS)]);
            let doc = fetch_lyrics_with_base(&base, "caDhdDkxLMU".into(), title.into(), artist.into(), None)
                .unwrap()
                .expect("lyric of the other video");
            assert_eq!(doc.id, "right", "{title} / {artist}");
        }
    }

    #[test]
    #[ignore = "hits the live Unheard Lyrics API"]
    fn live_finds_uploaded_lyrics_from_another_video() {
        for (id, title) in [("caDhdDkxLMU", "MENTIROSA (Extended Version)"), ("ASPDZSfnBIc", "MENTIROSA")] {
            clear_lyrics_cache();
            let bundle =
                fetch_lyrics_bundle(id.into(), title.into(), "Sadráck".into(), None, 0, None, None).unwrap();
            let doc = bundle.primary.expect("primary");
            assert_eq!(doc.title, "Mentirosa");
            assert_eq!(doc.provider, LyricSourceProvider::Unheard);
        }
    }

    #[test]
    fn toggles_lyric_vote_with_bearer_token() {
        let base = spawn_sequence_server(vec![("200 OK", r#"{"voted":true,"votes_count":12}"#)]);
        let res =
            toggle_lyric_vote_with_base(&base, "lyr-1".into(), "unh-ab23-cd45".into()).unwrap();
        assert!(res.voted);
        assert_eq!(res.votes_count, 12);
    }

    #[test]
    #[ignore = "Live parallel multi-provider lyrics test (run locally with --ignored)"]
    fn live_fetches_multi_provider_lyrics_bundle() {
        clear_lyrics_cache();
        let bundle = fetch_lyrics_bundle(
            "4NRXx6U8ABQ".to_string(),
            "Blinding Lights (Official Audio)".to_string(),
            "The Weeknd - Topic".to_string(),
            Some("After Hours".to_string()),
            200,
            None,
            None,
        )
        .expect("multi-provider lyrics bundle should succeed");

        let winner = bundle.primary.expect("should find winning lyrics");
        println!(
            "[LIVE LYRICS WINNER] provider={} sync={:?} lines={} alternatives={:?}",
            winner.provider_name,
            winner.sync_kind,
            winner.parsed.lines.len(),
            bundle
                .alternatives
                .iter()
                .map(|a| format!("{}:{:?}", a.provider_name, a.sync_kind))
                .collect::<Vec<_>>()
        );
        assert!(!winner.parsed.lines.is_empty());
    }
}
