pub mod ai;
pub mod auth;
pub mod innertube;
pub mod lrc;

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
    #[error("Not implemented yet: {feature}")]
    NotImplemented { feature: String },
}

pub(crate) fn build_http_client(timeout_secs: u64) -> Result<reqwest::blocking::Client, CoreError> {
    reqwest::blocking::Client::builder()
        .timeout(Duration::from_secs(timeout_secs))
        .user_agent("Unheard-Android/0.1.0 (Rust; UniFFI)")
        .build()
        .map_err(|e| CoreError::Network {
            reason: e.to_string(),
        })
}

#[uniffi::export]
pub fn unheard_core_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

pub use ai::{
    exchange_openrouter_pkce_code, translate_lyrics, validate_gemini_key, validate_openrouter_key,
    AiProvider,
};
pub use auth::{register_unheard_account, verify_unheard_token, RegisterResponse, UnheardProfile};
pub use innertube::{
    innertube_resolve_stream, innertube_search, AudioCodec, SearchFilter, SearchResult, StreamInfo,
    Thumbnail, Track,
};
pub use lrc::{
    detect_enhanced_lrc, find_active_line_index, parse_lrc, strip_lrc_timestamps, LrcLine,
    LrcMetadata, LrcWord, ParsedLyrics,
};
