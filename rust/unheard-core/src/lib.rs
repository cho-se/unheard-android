pub mod auth;
pub mod innertube;
pub mod lrc;
pub mod lyrics;
pub mod solver;

use std::sync::OnceLock;
use std::time::Duration;

uniffi::setup_scaffolding!();

#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum CoreError {
    #[error("Invalid input: {reason}")]
    InvalidInput { reason: String },
    #[error("Unauthorized: {reason}")]
    Unauthorized { reason: String },
    #[error("Conflict: {reason}")]
    Conflict { reason: String },
    #[error("Network error: {reason}")]
    Network { reason: String },
    #[error("API error ({status}): {reason}")]
    Api { status: u16, reason: String },
    #[error("Parse error: {reason}")]
    Parse { reason: String },
    #[error("Not available: {reason}")]
    NotFound { reason: String },
}

static GLOBAL_HTTP_CLIENT: OnceLock<reqwest::blocking::Client> = OnceLock::new();
static GLOBAL_ASYNC_HTTP_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
static GLOBAL_TOKIO_RUNTIME: OnceLock<tokio::runtime::Runtime> = OnceLock::new();

/// Single persistent blocking HTTP/2 + rustls client shared across the entire app lifecycle.
pub(crate) fn shared_http_client() -> Result<&'static reqwest::blocking::Client, CoreError> {
    if let Some(client) = GLOBAL_HTTP_CLIENT.get() {
        return Ok(client);
    }
    let built = reqwest::blocking::Client::builder()
        .use_rustls_tls()
        .http2_adaptive_window(true)
        .pool_idle_timeout(Duration::from_secs(90))
        .pool_max_idle_per_host(8)
        .tcp_keepalive(Duration::from_secs(45))
        .connect_timeout(Duration::from_secs(4))
        .timeout(Duration::from_secs(8))
        .user_agent("Unheard-Android/0.1.3 (Rust; UniFFI)")
        .build()
        .map_err(|e| CoreError::Network {
            reason: e.to_string(),
        })?;
    let _ = GLOBAL_HTTP_CLIENT.set(built);
    GLOBAL_HTTP_CLIENT.get().ok_or_else(|| CoreError::Network {
        reason: "Failed to initialize global HTTP client".to_string(),
    })
}

/// Persistent async HTTP/2 + rustls client for parallel multi-provider `tokio::join!` queries.
pub(crate) fn shared_async_http_client() -> Result<&'static reqwest::Client, CoreError> {
    if let Some(client) = GLOBAL_ASYNC_HTTP_CLIENT.get() {
        return Ok(client);
    }
    let built = reqwest::Client::builder()
        .use_rustls_tls()
        .http2_adaptive_window(true)
        .pool_idle_timeout(Duration::from_secs(90))
        .pool_max_idle_per_host(8)
        .tcp_keepalive(Duration::from_secs(45))
        .connect_timeout(Duration::from_millis(2500))
        .timeout(Duration::from_millis(3400))
        .user_agent("Unheard-Android/0.1.3 (https://github.com/cho-se/unheard-android)")
        .build()
        .map_err(|e| CoreError::Network {
            reason: e.to_string(),
        })?;
    let _ = GLOBAL_ASYNC_HTTP_CLIENT.set(built);
    GLOBAL_ASYNC_HTTP_CLIENT.get().ok_or_else(|| CoreError::Network {
        reason: "Failed to initialize async HTTP client".to_string(),
    })
}

/// Lightweight 2-worker Tokio runtime dedicated to parallel `tokio::join!` tasks.
pub(crate) fn shared_tokio_runtime() -> Result<&'static tokio::runtime::Runtime, CoreError> {
    if let Some(rt) = GLOBAL_TOKIO_RUNTIME.get() {
        return Ok(rt);
    }
    let built = tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .thread_name("unheard-async")
        .enable_all()
        .build()
        .map_err(|e| CoreError::Network {
            reason: format!("Tokio runtime init failed: {}", e),
        })?;
    let _ = GLOBAL_TOKIO_RUNTIME.set(built);
    GLOBAL_TOKIO_RUNTIME.get().ok_or_else(|| CoreError::Network {
        reason: "Failed to initialize Tokio runtime".to_string(),
    })
}

pub(crate) fn build_http_client(_timeout_secs: u64) -> Result<&'static reqwest::blocking::Client, CoreError> {
    shared_http_client()
}

#[uniffi::export]
pub fn unheard_core_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

pub use auth::{register_unheard_account, verify_unheard_token, RegisterResponse, UnheardProfile};
pub use innertube::{
    cache_external_stream, clear_stream_cache, get_browse_details, get_home_feed,
    get_search_suggestions, get_up_next, get_user_library, invalidate_cached_stream,
    prefetch_streams, refresh_audio_stream, resolve_audio_stream, resolve_audio_stream_excluding,
    search_music, AudioCodec, BrowseDetails, HomeFeed, HomeSection, MediaCollectionItem,
    MediaItemKind, SearchFilter, SearchResult, StreamInfo, Thumbnail, Track,
};
pub use solver::{register_js_evaluator, JsEvaluator};
pub use lrc::{
    detect_enhanced_lrc, find_active_line_index, parse_lrc, strip_lrc_timestamps, LrcLine,
    LrcMetadata, LrcWord, ParsedLyrics,
};
pub use lyrics::{
    clear_lyrics_cache, fetch_lyrics, fetch_lyrics_bundle, toggle_lyric_vote, LyricDocument,
    LyricSourceProvider, LyricSyncKind, LyricsBundle, VoteResult,
};
