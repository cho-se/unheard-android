use serde::{Deserialize, Serialize};

use crate::{build_http_client, CoreError};

const GEMINI_API_BASE: &str = "https://generativelanguage.googleapis.com/v1beta";
const OPENROUTER_API_BASE: &str = "https://openrouter.ai/api/v1";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum AiProvider {
    Gemini,
    OpenRouter,
}

#[derive(Debug, Serialize)]
struct GeminiGenerateRequest {
    system_instruction: GeminiContent,
    contents: Vec<GeminiContent>,
}

#[derive(Debug, Serialize, Deserialize)]
struct GeminiContent {
    parts: Vec<GeminiPart>,
}

#[derive(Debug, Serialize, Deserialize)]
struct GeminiPart {
    text: String,
}

#[derive(Debug, Deserialize)]
struct GeminiGenerateResponse {
    candidates: Option<Vec<GeminiCandidate>>,
}

#[derive(Debug, Deserialize)]
struct GeminiCandidate {
    content: Option<GeminiContent>,
}

#[derive(Debug, Serialize)]
struct OpenRouterChatRequest<'a> {
    model: &'a str,
    messages: Vec<OpenRouterMessage<'a>>,
    temperature: f32,
}

#[derive(Debug, Serialize)]
struct OpenRouterMessage<'a> {
    role: &'a str,
    content: &'a str,
}

#[derive(Debug, Deserialize)]
struct OpenRouterChatResponse {
    choices: Option<Vec<OpenRouterChoice>>,
}

#[derive(Debug, Deserialize)]
struct OpenRouterChoice {
    message: Option<OpenRouterChoiceMessage>,
}

#[derive(Debug, Deserialize)]
struct OpenRouterChoiceMessage {
    content: Option<String>,
}

#[derive(Debug, Serialize)]
struct OpenRouterPkcePayload<'a> {
    code: &'a str,
    code_verifier: &'a str,
    code_challenge_method: &'a str,
}

#[derive(Debug, Deserialize)]
struct OpenRouterPkceResponse {
    key: Option<String>,
}

pub(crate) fn validate_gemini_key_with_base(
    base_url: &str,
    api_key: String,
) -> Result<bool, CoreError> {
    let trimmed = api_key.trim();
    if trimmed.is_empty() {
        return Err(CoreError::InvalidInput {
            message: "Gemini API key cannot be empty".to_string(),
        });
    }

    let client = build_http_client(12)?;
    let url = format!("{}/models?pageSize=1", base_url.trim_end_matches('/'));
    let response = client
        .get(url)
        .header("x-goog-api-key", trimmed)
        .send()
        .map_err(|e| CoreError::Network {
            message: e.to_string(),
        })?;

    match response.status().as_u16() {
        200..=299 => Ok(true),
        400 | 401 | 403 => Ok(false),
        status => Err(CoreError::Api {
            status,
            message: "Unexpected status from Gemini API".to_string(),
        }),
    }
}

pub(crate) fn validate_openrouter_key_with_base(
    base_url: &str,
    api_key: String,
) -> Result<bool, CoreError> {
    let trimmed = api_key.trim();
    if trimmed.is_empty() {
        return Err(CoreError::InvalidInput {
            message: "OpenRouter API key cannot be empty".to_string(),
        });
    }

    let client = build_http_client(12)?;
    let url = format!("{}/auth/key", base_url.trim_end_matches('/'));
    let response = client
        .get(url)
        .header("Authorization", format!("Bearer {}", trimmed))
        .header("HTTP-Referer", "https://cho-se.github.io/unheard/")
        .header("X-Title", "Unheard Android")
        .send()
        .map_err(|e| CoreError::Network {
            message: e.to_string(),
        })?;

    match response.status().as_u16() {
        200..=299 => Ok(true),
        401 | 403 => Ok(false),
        status => Err(CoreError::Api {
            status,
            message: "Unexpected status from OpenRouter API".to_string(),
        }),
    }
}

pub(crate) fn exchange_openrouter_pkce_with_base(
    base_url: &str,
    code: String,
    code_verifier: String,
) -> Result<String, CoreError> {
    let code_trimmed = code.trim();
    let verifier_trimmed = code_verifier.trim();
    if code_trimmed.is_empty() || verifier_trimmed.is_empty() {
        return Err(CoreError::InvalidInput {
            message: "PKCE code and code_verifier are required".to_string(),
        });
    }

    let client = build_http_client(15)?;
    let url = format!("{}/auth/keys", base_url.trim_end_matches('/'));
    let response = client
        .post(url)
        .json(&OpenRouterPkcePayload {
            code: code_trimmed,
            code_verifier: verifier_trimmed,
            code_challenge_method: "S256",
        })
        .send()
        .map_err(|e| CoreError::Network {
            message: e.to_string(),
        })?;

    let status = response.status().as_u16();
    let body = response.text().map_err(|e| CoreError::Network {
        message: e.to_string(),
    })?;

    if !(200..=299).contains(&status) {
        return Err(CoreError::Api {
            status,
            message: format!("OpenRouter PKCE exchange failed ({})", status),
        });
    }

    let parsed: OpenRouterPkceResponse =
        serde_json::from_str(&body).map_err(|e| CoreError::Parse {
            message: format!("Invalid PKCE response JSON: {}", e),
        })?;

    parsed
        .key
        .filter(|k| !k.trim().is_empty())
        .ok_or_else(|| CoreError::Parse {
            message: "OpenRouter PKCE response did not include an API key".to_string(),
        })
}

pub(crate) fn translate_lyrics_with_base(
    provider: AiProvider,
    base_url: &str,
    api_key: String,
    lyrics_text: String,
    target_lang: String,
) -> Result<String, CoreError> {
    let key = api_key.trim();
    if key.is_empty() {
        return Err(CoreError::InvalidInput {
            message: "API key cannot be empty".to_string(),
        });
    }
    if lyrics_text.trim().is_empty() {
        return Err(CoreError::InvalidInput {
            message: "Lyrics text cannot be empty".to_string(),
        });
    }
    let lang = target_lang.trim();
    if lang.is_empty() {
        return Err(CoreError::InvalidInput {
            message: "Target language cannot be empty".to_string(),
        });
    }

    let system_prompt = format!(
        "You are a poetic song lyrics translator for Unheard. Translate the provided lyrics into '{}' while keeping every single LRC timestamp ([mm:ss.xx] or <mm:ss.xx>) and line count strictly intact. Return ONLY the translated lyrics without markdown fences or commentary.",
        lang
    );

    let client = build_http_client(25)?;

    match provider {
        AiProvider::Gemini => {
            let url = format!(
                "{}/models/gemini-2.5-flash:generateContent",
                base_url.trim_end_matches('/')
            );
            let req_body = GeminiGenerateRequest {
                system_instruction: GeminiContent {
                    parts: vec![GeminiPart {
                        text: system_prompt,
                    }],
                },
                contents: vec![GeminiContent {
                    parts: vec![GeminiPart { text: lyrics_text }],
                }],
            };
            let resp = client
                .post(url)
                .header("x-goog-api-key", key)
                .json(&req_body)
                .send()
                .map_err(|e| CoreError::Network {
                    message: e.to_string(),
                })?;

            let status = resp.status().as_u16();
            let body = resp.text().map_err(|e| CoreError::Network {
                message: e.to_string(),
            })?;

            if status == 401 || status == 403 {
                return Err(CoreError::Unauthorized {
                    message: "Invalid Gemini API key".to_string(),
                });
            }
            if !(200..=299).contains(&status) {
                return Err(CoreError::Api {
                    status,
                    message: "Gemini translation request failed".to_string(),
                });
            }

            let parsed: GeminiGenerateResponse =
                serde_json::from_str(&body).map_err(|e| CoreError::Parse {
                    message: format!("Invalid Gemini JSON: {}", e),
                })?;

            let text = parsed
                .candidates
                .and_then(|mut c| c.drain(..).next())
                .and_then(|c| c.content)
                .and_then(|mut c| c.parts.drain(..).next())
                .map(|p| p.text.trim().to_string())
                .filter(|s| !s.is_empty())
                .ok_or_else(|| CoreError::Parse {
                    message: "Empty translation returned by Gemini".to_string(),
                })?;

            Ok(text)
        }
        AiProvider::OpenRouter => {
            let url = format!("{}/chat/completions", base_url.trim_end_matches('/'));
            let req_body = OpenRouterChatRequest {
                model: "openrouter/auto",
                messages: vec![
                    OpenRouterMessage {
                        role: "system",
                        content: &system_prompt,
                    },
                    OpenRouterMessage {
                        role: "user",
                        content: &lyrics_text,
                    },
                ],
                temperature: 0.2,
            };
            let resp = client
                .post(url)
                .header("Authorization", format!("Bearer {}", key))
                .header("HTTP-Referer", "https://cho-se.github.io/unheard/")
                .header("X-Title", "Unheard Android")
                .json(&req_body)
                .send()
                .map_err(|e| CoreError::Network {
                    message: e.to_string(),
                })?;

            let status = resp.status().as_u16();
            let body = resp.text().map_err(|e| CoreError::Network {
                message: e.to_string(),
            })?;

            if status == 401 || status == 403 {
                return Err(CoreError::Unauthorized {
                    message: "Invalid OpenRouter API key".to_string(),
                });
            }
            if !(200..=299).contains(&status) {
                return Err(CoreError::Api {
                    status,
                    message: "OpenRouter translation request failed".to_string(),
                });
            }

            let parsed: OpenRouterChatResponse =
                serde_json::from_str(&body).map_err(|e| CoreError::Parse {
                    message: format!("Invalid OpenRouter JSON: {}", e),
                })?;

            let text = parsed
                .choices
                .and_then(|mut ch| ch.drain(..).next())
                .and_then(|c| c.message)
                .and_then(|m| m.content)
                .map(|t| t.trim().to_string())
                .filter(|s| !s.is_empty())
                .ok_or_else(|| CoreError::Parse {
                    message: "Empty translation returned by OpenRouter".to_string(),
                })?;

            Ok(text)
        }
    }
}

#[uniffi::export]
pub fn validate_gemini_key(api_key: String) -> Result<bool, CoreError> {
    validate_gemini_key_with_base(GEMINI_API_BASE, api_key)
}

#[uniffi::export]
pub fn validate_openrouter_key(api_key: String) -> Result<bool, CoreError> {
    validate_openrouter_key_with_base(OPENROUTER_API_BASE, api_key)
}

#[uniffi::export]
pub fn exchange_openrouter_pkce_code(
    code: String,
    code_verifier: String,
) -> Result<String, CoreError> {
    exchange_openrouter_pkce_with_base(OPENROUTER_API_BASE, code, code_verifier)
}

#[uniffi::export]
pub fn translate_lyrics(
    provider: AiProvider,
    api_key: String,
    lyrics_text: String,
    target_lang: String,
) -> Result<String, CoreError> {
    let base = match provider {
        AiProvider::Gemini => GEMINI_API_BASE,
        AiProvider::OpenRouter => OPENROUTER_API_BASE,
    };
    translate_lyrics_with_base(provider, base, api_key, lyrics_text, target_lang)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{Read, Write};
    use std::net::TcpListener;
    use std::thread;

    fn spawn_mock(status_line: &'static str, body: &'static str) -> String {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                let mut buf = [0u8; 4096];
                let _ = stream.read(&mut buf);
                let resp = format!(
                    "HTTP/1.1 {}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                    status_line,
                    body.len(),
                    body
                );
                let _ = stream.write_all(resp.as_bytes());
            }
        });
        format!("http://{}", addr)
    }

    #[test]
    fn validates_gemini_and_openrouter_keys() {
        let ok_gemini = spawn_mock("200 OK", r#"{"models":[]}"#);
        assert!(validate_gemini_key_with_base(&ok_gemini, "AIza-test".into()).unwrap());

        let bad_gemini = spawn_mock("400 Bad Request", r#"{"error":{"message":"API key not valid"}}"#);
        assert!(!validate_gemini_key_with_base(&bad_gemini, "bad-key".into()).unwrap());

        let ok_or = spawn_mock("200 OK", r#"{"data":{"label":"unheard"}}"#);
        assert!(validate_openrouter_key_with_base(&ok_or, "sk-or-v1-abc".into()).unwrap());

        let bad_or = spawn_mock("401 Unauthorized", r#"{"error":{"message":"No auth"}}"#);
        assert!(!validate_openrouter_key_with_base(&bad_or, "sk-or-bad".into()).unwrap());
    }

    #[test]
    fn exchanges_openrouter_pkce_code() {
        let pkce_srv = spawn_mock("200 OK", r#"{"key":"sk-or-v1-pkce-generated"}"#);
        let key = exchange_openrouter_pkce_with_base(&pkce_srv, "code123".into(), "verifier456".into())
            .unwrap();
        assert_eq!(key, "sk-or-v1-pkce-generated");
    }

    #[test]
    fn translates_lyrics_with_both_providers() {
        let gemini_srv = spawn_mock(
            "200 OK",
            r#"{"candidates":[{"content":{"parts":[{"text":"[00:10.00] Hola mundo"}]}}]}"#,
        );
        let out_g = translate_lyrics_with_base(
            AiProvider::Gemini,
            &gemini_srv,
            "AIza-123".into(),
            "[00:10.00] Hello world".into(),
            "es".into(),
        )
        .unwrap();
        assert_eq!(out_g, "[00:10.00] Hola mundo");

        let or_srv = spawn_mock(
            "200 OK",
            r#"{"choices":[{"message":{"content":"[00:10.00] Привет мир"}}]}"#,
        );
        let out_or = translate_lyrics_with_base(
            AiProvider::OpenRouter,
            &or_srv,
            "sk-or-123".into(),
            "[00:10.00] Hello world".into(),
            "ru".into(),
        )
        .unwrap();
        assert_eq!(out_or, "[00:10.00] Привет мир");
    }
}
