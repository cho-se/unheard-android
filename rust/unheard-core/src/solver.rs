use crate::{shared_http_client, CoreError};
use once_cell::sync::Lazy;
use regex::Regex;
use serde_json::{json, Value};
use std::collections::HashMap;
use std::io::Write;
use std::process::{Command, Stdio};
use std::sync::{Mutex, OnceLock, RwLock};
use std::time::{SystemTime, UNIX_EPOCH};

const EJS_LIB_JS: &str = include_str!("../assets/ejs/yt.solver.lib.min.js");
const EJS_CORE_JS: &str = include_str!("../assets/ejs/yt.solver.core.min.js");

static PLAYER_ID_IFRAME_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"player\\/([0-9a-fA-F]{8})\\/"#).expect("valid iframe player regex"));
static PLAYER_ID_PLAIN_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"/s/player/([0-9a-fA-F]{8})/"#).expect("valid plain player regex"));
static STS_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r#"(?:signatureTimestamp|sts)\s*:\s*(\d{4,6})"#).expect("valid sts regex")
});

/// Optional platform JS evaluator registered by Android (`WebView.evaluateJavascript` on `"about:blank"`).
/// Keeps APK size ultra-small (0 KB native JS engine overhead) while reusing Chromium V8 in-process.
#[uniffi::export(callback_interface)]
pub trait JsEvaluator: Send + Sync {
    fn eval_js(&self, script: String) -> Result<String, CoreError>;
}

static REGISTERED_JS_EVALUATOR: OnceLock<RwLock<Option<Box<dyn JsEvaluator>>>> = OnceLock::new();

fn evaluator_slot() -> &'static RwLock<Option<Box<dyn JsEvaluator>>> {
    REGISTERED_JS_EVALUATOR.get_or_init(|| RwLock::new(None))
}

#[uniffi::export]
pub fn register_js_evaluator(evaluator: Box<dyn JsEvaluator>) {
    if let Ok(mut guard) = evaluator_slot().write() {
        *guard = Some(evaluator);
    }
}

#[derive(Clone)]
struct CachedPlayerScript {
    player_id: String,
    sts: Option<u32>,
    raw_js: Option<String>,
    preprocessed_player: Option<String>,
    checked_at_unix: u64,
}

static PLAYER_SCRIPT_CACHE: OnceLock<Mutex<Option<CachedPlayerScript>>> = OnceLock::new();
static SOLVED_CHALLENGE_MEMO: OnceLock<Mutex<HashMap<String, String>>> = OnceLock::new();

fn script_cache_lock() -> &'static Mutex<Option<CachedPlayerScript>> {
    PLAYER_SCRIPT_CACHE.get_or_init(|| Mutex::new(None))
}

fn challenge_memo_lock() -> &'static Mutex<HashMap<String, String>> {
    SOLVED_CHALLENGE_MEMO.get_or_init(|| Mutex::new(HashMap::with_capacity(128)))
}

fn unix_now() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(1_735_000_000)
}

fn build_boot_script() -> String {
    let mut out = String::with_capacity(EJS_LIB_JS.len() + EJS_CORE_JS.len() + 256);
    out.push_str(EJS_LIB_JS);
    out.push_str("\nglobalThis.require = function(m) { return (lib.lib || lib)[m]; };\n");
    out.push_str(EJS_CORE_JS);
    out.push_str(
        "\nglobalThis.__unheardEjsSolve = typeof jsc === 'function' ? jsc : jsc.default;\n'OK';",
    );
    out
}

fn eval_ejs_payload(payload: &Value) -> Result<Value, CoreError> {
    let payload_json = serde_json::to_string(payload).map_err(|e| CoreError::Parse {
        reason: format!("EJS serialize error: {}", e),
    })?;

    // 1. Try registered Android V8 callback first
    let has_registered = evaluator_slot()
        .read()
        .map(|g| g.is_some())
        .unwrap_or(false);

    let raw_output = if has_registered {
        let fast_call = format!(
            "(function(){{ if (typeof globalThis.__unheardEjsSolve !== 'function') return '__NEED_BOOT__'; return JSON.stringify(globalThis.__unheardEjsSolve({})); }})()",
            payload_json
        );
        let first_try = {
            let guard = evaluator_slot().read().map_err(|_| CoreError::Parse {
                reason: "JS evaluator lock poisoned".to_string(),
            })?;
            let eval = guard.as_ref().ok_or_else(|| CoreError::NotFound {
                reason: "No JS evaluator".to_string(),
            })?;
            eval.eval_js(fast_call.clone())?
        };

        if first_try.trim() == "__NEED_BOOT__" {
            let boot = build_boot_script();
            let guard = evaluator_slot().read().map_err(|_| CoreError::Parse {
                reason: "JS evaluator lock poisoned".to_string(),
            })?;
            let eval = guard.as_ref().ok_or_else(|| CoreError::NotFound {
                reason: "No JS evaluator".to_string(),
            })?;
            let _ = eval.eval_js(boot)?;
            eval.eval_js(fast_call)?
        } else {
            first_try
        }
    } else {
        // 2. Host fallback (`node`) for `cargo test` & desktop verification
        eval_with_node_cli(&payload_json)?
    };

    serde_json::from_str::<Value>(raw_output.trim()).map_err(|e| CoreError::Parse {
        reason: format!("EJS output parse failed: {}", e),
    })
}

fn eval_with_node_cli(payload_json: &str) -> Result<String, CoreError> {
    let mut full_script = build_boot_script();
    full_script.push_str("\nconst __input = ");
    full_script.push_str(payload_json);
    full_script.push_str(";\nprocess.stdout.write(JSON.stringify(globalThis.__unheardEjsSolve(__input)));\n");

    let mut child = Command::new("node")
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .map_err(|e| CoreError::NotFound {
            reason: format!("No Android JsEvaluator registered and node unavailable: {}", e),
        })?;

    if let Some(mut stdin) = child.stdin.take() {
        stdin
            .write_all(full_script.as_bytes())
            .map_err(|e| CoreError::Parse {
                reason: format!("Failed writing JS to node: {}", e),
            })?;
    }

    let output = child.wait_with_output().map_err(|e| CoreError::Parse {
        reason: format!("Node execution error: {}", e),
    })?;

    if !output.status.success() {
        let stderr = String::from_utf8_lossy(&output.stderr);
        return Err(CoreError::Parse {
            reason: format!("Node solver failed: {}", stderr.trim()),
        });
    }

    String::from_utf8(output.stdout).map_err(|e| CoreError::Parse {
        reason: format!("Invalid UTF-8 from node solver: {}", e),
    })
}

fn fetch_current_player_id(client: &reqwest::blocking::Client) -> Result<String, CoreError> {
    let iframe_resp = client
        .get("https://www.youtube.com/iframe_api")
        .header(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36",
        )
        .send()
        .map_err(|e| CoreError::Network {
            reason: format!("iframe_api fetch failed: {}", e),
        })?;

    if iframe_resp.status().is_success() {
        if let Ok(text) = iframe_resp.text() {
            if let Some(cap) = PLAYER_ID_IFRAME_RE
                .captures(&text)
                .or_else(|| PLAYER_ID_PLAIN_RE.captures(&text))
            {
                if let Some(m) = cap.get(1) {
                    return Ok(m.as_str().to_string());
                }
            }
        }
    }

    let embed_resp = client
        .get("https://www.youtube.com/embed/")
        .header(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36",
        )
        .send()
        .map_err(|e| CoreError::Network {
            reason: format!("embed fetch failed: {}", e),
        })?;

    let text = embed_resp.text().unwrap_or_default();
    if let Some(cap) = PLAYER_ID_PLAIN_RE.captures(&text) {
        if let Some(m) = cap.get(1) {
            return Ok(m.as_str().to_string());
        }
    }

    Err(CoreError::Parse {
        reason: "Could not locate YouTube player_id".to_string(),
    })
}

fn download_player_js(
    client: &reqwest::blocking::Client,
    player_id: &str,
) -> Result<String, CoreError> {
    let candidates = [
        format!(
            "https://www.youtube.com/s/player/{}/tv-player-ias.vflset/tv-player-ias.js",
            player_id
        ),
        format!(
            "https://www.youtube.com/s/player/{}/player_ias.vflset/en_US/base.js",
            player_id
        ),
    ];

    for url in &candidates {
        if let Ok(resp) = client
            .get(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (SMART-TV; LINUX; Tizen 9.0) AppleWebKit/537.36 (KHTML, like Gecko) 120.0.6099.5/9.0 TV Safari/537.36",
            )
            .send()
        {
            if resp.status().is_success() {
                if let Ok(js) = resp.text() {
                    if js.len() > 100_000 {
                        return Ok(js);
                    }
                }
            }
        }
    }

    Err(CoreError::Network {
        reason: format!("Failed to download player JS for {}", player_id),
    })
}

fn ensure_player_script_loaded() -> Result<CachedPlayerScript, CoreError> {
    let now = unix_now();
    if let Ok(guard) = script_cache_lock().lock() {
        if let Some(ref cached) = *guard {
            if now.saturating_sub(cached.checked_at_unix) < 3_600 {
                return Ok(cached.clone());
            }
        }
    }

    let client = shared_http_client()?;
    let latest_id = fetch_current_player_id(client)?;

    if let Ok(mut guard) = script_cache_lock().lock() {
        if let Some(ref mut cached) = *guard {
            if cached.player_id == latest_id
                && (cached.preprocessed_player.is_some() || cached.raw_js.is_some())
            {
                cached.checked_at_unix = now;
                return Ok(cached.clone());
            }
        }
    }

    let js = download_player_js(client, &latest_id)?;
    let sts = STS_RE
        .captures(&js)
        .and_then(|c| c.get(1))
        .and_then(|m| m.as_str().parse::<u32>().ok());

    let fresh = CachedPlayerScript {
        player_id: latest_id,
        sts,
        raw_js: Some(js),
        preprocessed_player: None,
        checked_at_unix: now,
    };

    if let Ok(mut guard) = script_cache_lock().lock() {
        *guard = Some(fresh.clone());
    }
    Ok(fresh)
}

/// Returns the current YouTube player `signatureTimestamp` (`sts`) required by `TVHTML5` and `WEB_REMIX`.
pub(crate) fn get_or_fetch_signature_timestamp() -> Option<u32> {
    ensure_player_script_loaded().ok().and_then(|s| s.sts)
}

/// Solves optional `(sig, n)` challenges using `yt-dlp/ejs` and caches the compact `preprocessed_player`
/// (dropping the ~2 MB raw `player.js` from RAM immediately after first extraction!).
pub(crate) fn solve_challenges(
    raw_sig: Option<&str>,
    raw_n: Option<&str>,
) -> Result<(Option<String>, Option<String>), CoreError> {
    let want_sig = raw_sig.map(str::trim).filter(|s| !s.is_empty());
    let want_n = raw_n.map(str::trim).filter(|s| !s.is_empty());
    if want_sig.is_none() && want_n.is_none() {
        return Ok((None, None));
    }

    let script = ensure_player_script_loaded()?;
    let mut solved_sig: Option<String> = None;
    let mut solved_n: Option<String> = None;

    if let Ok(memo) = challenge_memo_lock().lock() {
        if let Some(s) = want_sig {
            solved_sig = memo.get(&format!("{}:sig:{}", script.player_id, s)).cloned();
        }
        if let Some(n) = want_n {
            solved_n = memo.get(&format!("{}:n:{}", script.player_id, n)).cloned();
        }
    }

    let need_sig = want_sig.filter(|_| solved_sig.is_none());
    let need_n = want_n.filter(|_| solved_n.is_none());
    if need_sig.is_none() && need_n.is_none() {
        return Ok((solved_sig, solved_n));
    }

    let mut requests = Vec::with_capacity(2);
    if let Some(s) = need_sig {
        requests.push(json!({ "type": "sig", "challenges": [s] }));
    }
    if let Some(n) = need_n {
        requests.push(json!({ "type": "n", "challenges": [n] }));
    }

    let payload = if let Some(ref pre) = script.preprocessed_player {
        json!({
            "type": "preprocessed",
            "preprocessed_player": pre,
            "requests": requests
        })
    } else if let Some(ref raw_js) = script.raw_js {
        json!({
            "type": "player",
            "player": raw_js,
            "output_preprocessed": true,
            "requests": requests
        })
    } else {
        // Re-fetch raw JS if somehow cleared
        if let Ok(mut guard) = script_cache_lock().lock() {
            *guard = None;
        }
        let reloaded = ensure_player_script_loaded()?;
        let raw_js = reloaded.raw_js.ok_or_else(|| CoreError::Parse {
            reason: "Missing raw player JS".to_string(),
        })?;
        json!({
            "type": "player",
            "player": raw_js,
            "output_preprocessed": true,
            "requests": requests
        })
    };

    let result = eval_ejs_payload(&payload)?;

    // Save compact ~5 KB preprocessed solver & free the ~2 MB raw player.js from RAM!
    if let Some(pre) = result.get("preprocessed_player").and_then(Value::as_str) {
        if !pre.is_empty() {
            if let Ok(mut guard) = script_cache_lock().lock() {
                if let Some(ref mut cached) = *guard {
                    if cached.player_id == script.player_id {
                        cached.preprocessed_player = Some(pre.to_string());
                        cached.raw_js = None;
                    }
                }
            }
        }
    }

    let responses = result
        .get("responses")
        .and_then(Value::as_array)
        .ok_or_else(|| CoreError::Parse {
            reason: "EJS result missing responses array".to_string(),
        })?;

    let mut idx = 0usize;
    if let Some(s) = need_sig {
        let resp = responses.get(idx).ok_or_else(|| CoreError::Parse {
            reason: "Missing sig response".to_string(),
        })?;
        idx += 1;
        if resp.get("type").and_then(Value::as_str) == Some("error") {
            let err_msg = resp
                .get("error")
                .and_then(Value::as_str)
                .unwrap_or("sig error");
            return Err(CoreError::Parse {
                reason: format!("EJS sig failed: {}", err_msg),
            });
        }
        let val = resp
            .get("data")
            .and_then(|d| d.get(s))
            .and_then(Value::as_str)
            .ok_or_else(|| CoreError::Parse {
                reason: "Missing solved sig value".to_string(),
            })?
            .to_string();
        if let Ok(mut memo) = challenge_memo_lock().lock() {
            if memo.len() >= 256 {
                memo.clear();
            }
            memo.insert(format!("{}:sig:{}", script.player_id, s), val.clone());
        }
        solved_sig = Some(val);
    }

    if let Some(n) = need_n {
        let resp = responses.get(idx).ok_or_else(|| CoreError::Parse {
            reason: "Missing n response".to_string(),
        })?;
        if resp.get("type").and_then(Value::as_str) == Some("error") {
            let err_msg = resp
                .get("error")
                .and_then(Value::as_str)
                .unwrap_or("n error");
            return Err(CoreError::Parse {
                reason: format!("EJS n failed: {}", err_msg),
            });
        }
        let val = resp
            .get("data")
            .and_then(|d| d.get(n))
            .and_then(Value::as_str)
            .ok_or_else(|| CoreError::Parse {
                reason: "Missing solved n value".to_string(),
            })?
            .to_string();
        if let Ok(mut memo) = challenge_memo_lock().lock() {
            if memo.len() >= 256 {
                memo.clear();
            }
            memo.insert(format!("{}:n:{}", script.player_id, n), val.clone());
        }
        solved_n = Some(val);
    }

    Ok((solved_sig, solved_n))
}

fn extract_query_param(url: &str, key: &str) -> Option<String> {
    let (_, query) = url.split_once('?')?;
    for pair in query.split('&') {
        let (k, v) = pair.split_once('=').unwrap_or((pair, ""));
        if k == key {
            return urlencoding::decode(v).ok().map(|c| c.into_owned());
        }
    }
    None
}

fn replace_or_append_query_param(url: &str, key: &str, raw_value: &str) -> String {
    let encoded_val = urlencoding::encode(raw_value);
    if let Some((base, query)) = url.split_once('?') {
        let mut found = false;
        let mut parts: Vec<String> = Vec::new();
        for pair in query.split('&') {
            if pair.is_empty() {
                continue;
            }
            let (k, _) = pair.split_once('=').unwrap_or((pair, ""));
            if k == key {
                parts.push(format!("{}={}", key, encoded_val));
                found = true;
            } else {
                parts.push(pair.to_string());
            }
        }
        if !found {
            parts.push(format!("{}={}", key, encoded_val));
        }
        format!("{}?{}", base, parts.join("&"))
    } else {
        format!("{}?{}={}", url, key, encoded_val)
    }
}

/// Deciphers an adaptiveFormat entry that uses either `signatureCipher`/`cipher` (`s`, `sp`, `url`)
/// OR a direct `url` carrying an obfuscated throttling `&n=` query parameter.
pub(crate) fn decipher_adaptive_format_url(fmt: &Value) -> Result<String, String> {
    if let Some(direct_url) = fmt
        .get("url")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|u| !u.is_empty())
    {
        if let Some(raw_n) = extract_query_param(direct_url, "n") {
            if let Ok((_, Some(solved_n))) = solve_challenges(None, Some(&raw_n)) {
                return Ok(replace_or_append_query_param(direct_url, "n", &solved_n));
            }
        }
        return Ok(direct_url.to_string());
    }

    let cipher_str = fmt
        .get("signatureCipher")
        .or_else(|| fmt.get("cipher"))
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| "NO_DIRECT_URL".to_string())?;

    let mut raw_s: Option<String> = None;
    let mut sp = "sig".to_string();
    let mut base_url: Option<String> = None;

    for pair in cipher_str.split('&') {
        let (k, v) = match pair.split_once('=') {
            Some(kv) => kv,
            None => continue,
        };
        let decoded = urlencoding::decode(v)
            .map(|c| c.into_owned())
            .unwrap_or_else(|_| v.to_string());
        match k {
            "s" => raw_s = Some(decoded),
            "sp" if !decoded.is_empty() => sp = decoded,
            "url" => base_url = Some(decoded),
            _ => {}
        }
    }

    let mut url = base_url.filter(|u| !u.is_empty()).ok_or_else(|| {
        "SIGNATURE_CIPHER_ONLY: missing base url inside signatureCipher".to_string()
    })?;
    let raw_n = extract_query_param(&url, "n");

    let (solved_sig, solved_n) = solve_challenges(raw_s.as_deref(), raw_n.as_deref())
        .map_err(|e| format!("SIGNATURE_CIPHER_ONLY: {}", e))?;

    if let Some(n_val) = solved_n {
        url = replace_or_append_query_param(&url, "n", &n_val);
    }
    if let Some(sig_val) = solved_sig {
        url = replace_or_append_query_param(&url, &sp, &sig_val);
    }

    Ok(url)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn replaces_and_appends_query_params_cleanly() {
        let base = "https://rr2---sn.googlevideo.com/videoplayback?itag=251&n=OLD_N&mime=audio%2Fwebm";
        let updated = replace_or_append_query_param(base, "n", "NEW_N");
        assert!(updated.contains("n=NEW_N"));
        assert!(!updated.contains("OLD_N"));

        let with_sig = replace_or_append_query_param(&updated, "sig", "A=B&C");
        assert!(with_sig.contains("&sig=A%3DB%26C"));
    }

    #[test]
    #[ignore = "Live YouTube player.js sts + yt-dlp/ejs n-parameter & preprocessed cache verification"]
    fn live_ejs_extracts_and_solves_youtube_player_challenges() {
        let sts = get_or_fetch_signature_timestamp().expect("Must extract live YouTube sts");
        assert!(sts > 18_000, "Valid sts expected, got {}", sts);

        let t0 = std::time::Instant::now();
        let (_, solved_n1) = solve_challenges(None, Some("ZdZIqFPQK-Ty8w6"))
            .expect("First yt-dlp/ejs preprocess + n solve must succeed");
        let cold_ms = t0.elapsed().as_millis();
        let n1 = solved_n1.expect("Must return solved n");
        assert!(!n1.is_empty() && n1 != "ZdZIqFPQK-Ty8w6");

        // Second solve with a different n challenge exercises the ~5 KB cached `preprocessed_player`!
        let t1 = std::time::Instant::now();
        let (_, solved_n2) = solve_challenges(None, Some("aB3dE5fG7hJ9kL1"))
            .expect("Preprocessed cached yt-dlp/ejs solve must succeed");
        let warm_ms = t1.elapsed().as_millis();
        let n2 = solved_n2.expect("Must return second solved n");
        assert!(!n2.is_empty() && n2 != "aB3dE5fG7hJ9kL1");
        println!(
            "[LIVE EJS SOLVER] sts={} n1={} (cold={}ms) n2={} (preprocessed={}ms)",
            sts, n1, cold_ms, n2, warm_ms
        );
    }
}
