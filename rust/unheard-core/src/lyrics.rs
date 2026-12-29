use serde::{Deserialize, Serialize};

use crate::auth::{normalize_unheard_token, UNHEARD_API_BASE};
use crate::lrc::{parse_lrc, ParsedLyrics};
use crate::{build_http_client, CoreError};

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct LyricDocument {
    pub id: String,
    pub track_id: String,
    pub title: String,
    pub artist: String,
    pub format: String,
    pub raw_content: String,
    pub author_username: Option<String>,
    pub author_avatar_url: Option<String>,
    pub votes_count: u32,
    pub user_voted: bool,
    pub parsed: ParsedLyrics,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct VoteResult {
    pub voted: bool,
    pub votes_count: u32,
}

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

fn normalize_for_match(s: &str) -> String {
    s.to_lowercase()
        .chars()
        .filter(|c| c.is_alphanumeric() || c.is_whitespace())
        .collect::<String>()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}

fn row_to_document(row: RawLyricRow) -> LyricDocument {
    let parsed = parse_lrc(row.content.clone());
    LyricDocument {
        id: row.id,
        track_id: row.track_id,
        title: row.title,
        artist: row.artist,
        format: row.format,
        raw_content: row.content,
        author_username: row.username,
        author_avatar_url: row.avatar_url,
        votes_count: row.votes_count,
        user_voted: row.user_voted,
        parsed,
    }
}

fn query_lyrics_endpoint(
    client: &reqwest::blocking::Client,
    url: &str,
    bearer: Option<&str>,
) -> Result<Vec<RawLyricRow>, CoreError> {
    let mut req = client.get(url).header("Accept", "application/json");
    if let Some(tok) = bearer {
        req = req.header("Authorization", format!("Bearer {}", tok));
    }
    let resp = req.send().map_err(|e| CoreError::Network {
        reason: e.to_string(),
    })?;
    let status = resp.status().as_u16();
    if status == 404 {
        return Ok(Vec::new());
    }
    if !(200..=299).contains(&status) {
        return Err(CoreError::Api {
            status,
            reason: format!("Lyrics API returned status {}", status),
        });
    }
    let body = resp.text().map_err(|e| CoreError::Network {
        reason: e.to_string(),
    })?;
    let parsed: LyricsListResponse =
        serde_json::from_str(&body).map_err(|e| CoreError::Parse {
            reason: format!("Invalid lyrics JSON: {}", e),
        })?;
    Ok(parsed.lyrics.unwrap_or_default())
}

pub(crate) fn fetch_lyrics_with_base(
    base_url: &str,
    track_id: String,
    title: String,
    artist: String,
    unheard_token: Option<String>,
) -> Result<Option<LyricDocument>, CoreError> {
    let base = base_url.trim_end_matches('/');
    let clean_track_id = track_id.trim();
    let clean_title = title.trim();
    let clean_artist = artist.trim();

    let bearer = unheard_token
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .and_then(|s| normalize_unheard_token(s).ok());

    let client = build_http_client(12)?;

    // 1. Exact track_id lookup first (ordered by votes_count DESC on Worker)
    if !clean_track_id.is_empty() {
        let exact_url = format!(
            "{}/api/lyrics/{}",
            base,
            urlencoding::encode(clean_track_id)
        );
        if let Ok(mut rows) = query_lyrics_endpoint(&client, &exact_url, bearer.as_deref()) {
            if !rows.is_empty() {
                return Ok(Some(row_to_document(rows.remove(0))));
            }
        }
    }

    // 2. Fallback search by "{title} {artist}"
    if !clean_title.is_empty() {
        let combined_q = if clean_artist.is_empty() {
            clean_title.to_string()
        } else {
            format!("{} {}", clean_title, clean_artist)
        };
        let search_url = format!(
            "{}/api/lyrics?q={}&sort=votes",
            base,
            urlencoding::encode(&combined_q)
        );
        if let Ok(mut rows) = query_lyrics_endpoint(&client, &search_url, bearer.as_deref()) {
            if !rows.is_empty() {
                return Ok(Some(row_to_document(rows.remove(0))));
            }
        }

        // 3. Secondary title-only search filtered against artist (matches Worker SQL LIKE per column)
        if !clean_artist.is_empty() {
            let title_url = format!(
                "{}/api/lyrics?q={}&sort=votes",
                base,
                urlencoding::encode(clean_title)
            );
            if let Ok(rows) = query_lyrics_endpoint(&client, &title_url, bearer.as_deref()) {
                let norm_title = normalize_for_match(clean_title);
                let norm_artist = normalize_for_match(clean_artist);
                if let Some(matched) = rows.into_iter().find(|r| {
                    let rt = normalize_for_match(&r.title);
                    let ra = normalize_for_match(&r.artist);
                    (rt.contains(&norm_title) || norm_title.contains(&rt))
                        && (ra.is_empty()
                            || ra.contains(&norm_artist)
                            || norm_artist.contains(&ra))
                }) {
                    return Ok(Some(row_to_document(matched)));
                }
            }
        }
    }

    Ok(None)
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
    fetch_lyrics_with_base(UNHEARD_API_BASE, track_id, title, artist, unheard_token)
}

#[uniffi::export]
pub fn toggle_lyric_vote(lyric_id: String, unheard_token: String) -> Result<VoteResult, CoreError> {
    toggle_lyric_vote_with_base(UNHEARD_API_BASE, lyric_id, unheard_token)
}

#[cfg(test)]
mod tests {
    use super::*;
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
        assert_eq!(doc.parsed.lines[0].text, "Brilla");
    }

    #[test]
    fn toggles_lyric_vote_with_bearer_token() {
        let base = spawn_sequence_server(vec![("200 OK", r#"{"voted":true,"votes_count":12}"#)]);
        let res =
            toggle_lyric_vote_with_base(&base, "lyr-1".into(), "unh-ab23-cd45".into()).unwrap();
        assert!(res.voted);
        assert_eq!(res.votes_count, 12);
    }
}
