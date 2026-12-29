use serde::{Deserialize, Serialize};

use crate::CoreError;

/// Typed YouTube Music / InnerTube domain models ready for Phase 2 streaming implementation.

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
    pub album: Option<String>,
    pub duration_seconds: u32,
    pub thumbnails: Vec<Thumbnail>,
    pub is_explicit: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum SearchFilter {
    Songs,
    Videos,
    Albums,
    Artists,
    Playlists,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct SearchResult {
    pub query: String,
    pub filter: SearchFilter,
    pub tracks: Vec<Track>,
    pub continuation_token: Option<String>,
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
    pub stream_url: String,
    pub mime_type: String,
    pub codec: AudioCodec,
    pub bitrate_kbps: u32,
    pub sample_rate_hz: u32,
    pub content_length: Option<u64>,
    pub expires_at_unix: u64,
    pub loudness_db: Option<f32>,
}

#[uniffi::export]
pub fn innertube_search(query: String, filter: SearchFilter) -> Result<SearchResult, CoreError> {
    let cleaned = query.trim();
    if cleaned.is_empty() {
        return Err(CoreError::InvalidInput {
            message: "Search query cannot be empty".to_string(),
        });
    }
    Err(CoreError::NotImplemented {
        feature: format!("InnerTube search ({:?}) scheduled for Phase 2", filter),
    })
}

#[uniffi::export]
pub fn innertube_resolve_stream(video_id: String) -> Result<StreamInfo, CoreError> {
    let cleaned = video_id.trim();
    if cleaned.len() != 11 {
        return Err(CoreError::InvalidInput {
            message: "YouTube video_id must be 11 characters".to_string(),
        });
    }
    Err(CoreError::NotImplemented {
        feature: "InnerTube stream resolution scheduled for Phase 2".to_string(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_innertube_skeleton_inputs_and_models() {
        let track = Track {
            video_id: "dQw4w9WgXcQ".to_string(),
            title: "Unheard Demo".to_string(),
            artist: "cho-se".to_string(),
            album: Some("Phase 1".to_string()),
            duration_seconds: 213,
            thumbnails: vec![Thumbnail {
                url: "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg".to_string(),
                width: 480,
                height: 360,
            }],
            is_explicit: false,
        };
        assert_eq!(track.video_id.len(), 11);

        assert!(matches!(
            innertube_search("   ".into(), SearchFilter::Songs),
            Err(CoreError::InvalidInput { .. })
        ));
        assert!(matches!(
            innertube_search("Unheard".into(), SearchFilter::Songs),
            Err(CoreError::NotImplemented { .. })
        ));
        assert!(matches!(
            innertube_resolve_stream("short".into()),
            Err(CoreError::InvalidInput { .. })
        ));
        assert!(matches!(
            innertube_resolve_stream("dQw4w9WgXcQ".into()),
            Err(CoreError::NotImplemented { .. })
        ));
    }
}
