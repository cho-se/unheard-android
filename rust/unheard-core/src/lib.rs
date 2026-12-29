pub mod ai;
pub mod auth;
pub mod innertube;
pub mod lrc;

use std::time::Duration;

uniffi::setup_scaffolding!();

#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum CoreError {
    #[error("Invalid input: {message}")]
    InvalidInput { message: String },
    #[error("Unauthorized: {message}")]
    Unauthorized { message: String },
    #[error("Conflict: {message}")]
    Conflict { message: String },
    #[error("Network error: {message}")]
    Network { message: String },
    #[error("API error ({status}): {message}")]
    Api { status: u16, message: String },
    #[error("Parse error: {message}")]
    Parse { message: String },
    #[error("Not implemented yet: {feature}")]
    NotImplemented { feature: String },
}

pub(crate) fn build_http_client(timeout_secs: u64) -> Result<reqwest::blocking::Client, CoreError> {
    reqwest::blocking::Client::builder()
        .timeout(Duration::from_secs(timeout_secs))
        .user_agent("Unheard-Android/0.1.0 (Rust; UniFFI)")
        .build()
        .map_err(|e| CoreError::Network {
            message: e.to_string(),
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
