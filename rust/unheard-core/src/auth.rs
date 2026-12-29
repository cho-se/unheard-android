use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};

use crate::{build_http_client, CoreError};

pub const UNHEARD_API_BASE: &str = "https://unheard-api.chose-idgf.workers.dev";

static USERNAME_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"^[A-Za-z0-9_]{3,20}$").expect("valid username regex"));

static TOKEN_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"^UNH-[A-Z0-9]{4}-[A-Z0-9]{4}$").expect("valid Unheard token regex")
});

const VALID_PRESETS: &[&str] = &[
    "vinyl",
    "cassette",
    "headphones",
    "star-guitar",
    "waveform",
    "note",
];

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct UnheardProfile {
    pub id: String,
    pub username: String,
    pub avatar_url: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct RegisterResponse {
    pub token: String,
    pub profile: UnheardProfile,
}

#[derive(Debug, Deserialize)]
struct RawRegisterResponse {
    token: String,
    user: Option<UnheardProfile>,
    id: Option<String>,
    username: Option<String>,
    avatar_url: Option<String>,
}

#[derive(Debug, Deserialize)]
struct ApiErrorPayload {
    error: Option<String>,
}

#[derive(Debug, Serialize)]
struct RegisterPayload<'a> {
    username: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    avatar_preset: Option<&'a str>,
}

fn extract_error_message(body: &str, fallback: &str) -> String {
    serde_json::from_str::<ApiErrorPayload>(body)
        .ok()
        .and_then(|p| p.error)
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| fallback.to_string())
}

pub fn normalize_unheard_token(raw: &str) -> Result<String, CoreError> {
    let cleaned = raw.trim().to_uppercase();
    if cleaned.is_empty() {
        return Err(CoreError::InvalidInput {
            message: "Token cannot be empty".to_string(),
        });
    }
    if !TOKEN_RE.is_match(&cleaned) {
        return Err(CoreError::InvalidInput {
            message: "Token must match UNH-XXXX-XXXX format".to_string(),
        });
    }
    Ok(cleaned)
}

pub(crate) fn verify_unheard_token_with_base(
    base_url: &str,
    token: String,
) -> Result<UnheardProfile, CoreError> {
    let normalized = normalize_unheard_token(&token)?;
    let client = build_http_client(12)?;
    let url = format!("{}/api/auth/verify", base_url.trim_end_matches('/'));

    let response = client
        .post(url)
        .header("Authorization", format!("Bearer {}", normalized))
        .header("Accept", "application/json")
        .send()
        .map_err(|e| CoreError::Network {
            message: e.to_string(),
        })?;

    let status = response.status().as_u16();
    let body = response.text().map_err(|e| CoreError::Network {
        message: e.to_string(),
    })?;

    match status {
        200..=299 => serde_json::from_str::<UnheardProfile>(&body).map_err(|e| CoreError::Parse {
            message: format!("Invalid profile JSON: {}", e),
        }),
        401 | 403 => Err(CoreError::Unauthorized {
            message: extract_error_message(&body, "Invalid Unheard token"),
        }),
        _ => Err(CoreError::Api {
            status,
            message: extract_error_message(&body, "Failed to verify Unheard token"),
        }),
    }
}

pub(crate) fn register_unheard_account_with_base(
    base_url: &str,
    username: String,
    avatar_preset: Option<String>,
) -> Result<RegisterResponse, CoreError> {
    let cleaned_username = username.trim().trim_start_matches('@').to_string();
    if !USERNAME_RE.is_match(&cleaned_username) {
        return Err(CoreError::InvalidInput {
            message: "Username must be 3 to 20 characters (letters, numbers, and underscores only)"
                .to_string(),
        });
    }

    let cleaned_preset = match avatar_preset {
        Some(raw) if !raw.trim().is_empty() => {
            let lowered = raw.trim().to_lowercase();
            if !VALID_PRESETS.contains(&lowered.as_str()) {
                return Err(CoreError::InvalidInput {
                    message: format!("Unsupported avatar_preset: {}", lowered),
                });
            }
            Some(lowered)
        }
        _ => None,
    };

    let client = build_http_client(12)?;
    let url = format!("{}/api/auth/register", base_url.trim_end_matches('/'));
    let payload = RegisterPayload {
        username: &cleaned_username,
        avatar_preset: cleaned_preset.as_deref(),
    };

    let response = client
        .post(url)
        .json(&payload)
        .send()
        .map_err(|e| CoreError::Network {
            message: e.to_string(),
        })?;

    let status = response.status().as_u16();
    let body = response.text().map_err(|e| CoreError::Network {
        message: e.to_string(),
    })?;

    match status {
        200..=299 => {
            let parsed: RawRegisterResponse =
                serde_json::from_str(&body).map_err(|e| CoreError::Parse {
                    message: format!("Invalid registration JSON: {}", e),
                })?;
            let profile = if let Some(user) = parsed.user {
                user
            } else {
                UnheardProfile {
                    id: parsed.id.ok_or_else(|| CoreError::Parse {
                        message: "Missing user id".to_string(),
                    })?,
                    username: parsed.username.ok_or_else(|| CoreError::Parse {
                        message: "Missing username".to_string(),
                    })?,
                    avatar_url: parsed.avatar_url,
                }
            };
            Ok(RegisterResponse {
                token: parsed.token,
                profile,
            })
        }
        400 => Err(CoreError::InvalidInput {
            message: extract_error_message(&body, "Invalid registration input"),
        }),
        409 => Err(CoreError::Conflict {
            message: extract_error_message(&body, "Username is already taken"),
        }),
        _ => Err(CoreError::Api {
            status,
            message: extract_error_message(&body, "Failed to register Unheard account"),
        }),
    }
}

#[uniffi::export]
pub fn verify_unheard_token(token: String) -> Result<UnheardProfile, CoreError> {
    verify_unheard_token_with_base(UNHEARD_API_BASE, token)
}

#[uniffi::export]
pub fn register_unheard_account(
    username: String,
    avatar_preset: Option<String>,
) -> Result<RegisterResponse, CoreError> {
    register_unheard_account_with_base(UNHEARD_API_BASE, username, avatar_preset)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{Read, Write};
    use std::net::TcpListener;
    use std::thread;

    fn spawn_one_shot_server(status_line: &'static str, response_body: &'static str) -> String {
        let listener = TcpListener::bind("127.0.0.1:0").expect("bind mock server");
        let addr = listener.local_addr().expect("local addr");
        thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                let mut buf = [0u8; 2048];
                let _ = stream.read(&mut buf);
                let reply = format!(
                    "HTTP/1.1 {}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                    status_line,
                    response_body.len(),
                    response_body
                );
                let _ = stream.write_all(reply.as_bytes());
            }
        });
        format!("http://{}", addr)
    }

    #[test]
    fn validates_token_format_before_network() {
        assert_eq!(
            normalize_unheard_token(" unh-abcd-2345 ").unwrap(),
            "UNH-ABCD-2345"
        );
        assert!(matches!(
            verify_unheard_token_with_base("http://127.0.0.1:9", "bad-token".into()),
            Err(CoreError::InvalidInput { .. })
        ));
    }

    #[test]
    fn verifies_valid_token_against_mock_worker() {
        let base = spawn_one_shot_server(
            "200 OK",
            r#"{"id":"u-123","username":"chose","avatar_url":"https://cho-se.github.io/unheard/assets/avatars/star-guitar.svg"}"#,
        );
        let profile = verify_unheard_token_with_base(&base, "unh-ab23-cd45".into()).unwrap();
        assert_eq!(profile.id, "u-123");
        assert_eq!(profile.username, "chose");
        assert!(profile.avatar_url.unwrap().ends_with("star-guitar.svg"));
    }

    #[test]
    fn maps_401_to_unauthorized() {
        let base = spawn_one_shot_server("401 Unauthorized", r#"{"error":"Invalid token"}"#);
        let err = verify_unheard_token_with_base(&base, "UNH-XXXX-YYYY".into()).unwrap_err();
        assert!(matches!(err, CoreError::Unauthorized { .. }));
    }

    #[test]
    fn registers_account_and_handles_conflict() {
        let base = spawn_one_shot_server(
            "201 Created",
            r#"{"token":"UNH-7788-99AA","user":{"id":"u-99","username":"melomano","avatar_url":null}}"#,
        );
        let res = register_unheard_account_with_base(
            &base,
            "@melomano".into(),
            Some("star-guitar".into()),
        )
        .unwrap();
        assert_eq!(res.token, "UNH-7788-99AA");
        assert_eq!(res.profile.username, "melomano");

        let base_conflict =
            spawn_one_shot_server("409 Conflict", r#"{"error":"Username is already taken"}"#);
        let conflict_err =
            register_unheard_account_with_base(&base_conflict, "melomano".into(), None)
                .unwrap_err();
        assert!(matches!(conflict_err, CoreError::Conflict { .. }));
    }

    #[test]
    fn rejects_invalid_username_or_preset() {
        assert!(matches!(
            register_unheard_account_with_base("http://127.0.0.1:9", "a!".into(), None),
            Err(CoreError::InvalidInput { .. })
        ));
        assert!(matches!(
            register_unheard_account_with_base(
                "http://127.0.0.1:9",
                "valid_user".into(),
                Some("unknown-icon".into())
            ),
            Err(CoreError::InvalidInput { .. })
        ));
    }
}
