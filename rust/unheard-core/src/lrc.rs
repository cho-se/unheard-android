use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};

static META_TAG_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?i)^\[(ti|ar|al|by|offset):\s*(.*?)\s*\]$").unwrap());
static LEADING_SQUARE_TAGS_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"^(?:\s*\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?\])+").unwrap());
static SINGLE_SQUARE_TIME_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]").unwrap());
static ANGLE_TIME_TEST_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>").unwrap());
static ANY_INLINE_WORD_TAG_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"[<\[](\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?[>\]]").unwrap());
static MULTI_SPACE_RE: Lazy<Regex> = Lazy::new(|| Regex::new(r"\s+").unwrap());

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct LrcMetadata {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub author: String,
    pub offset_ms: i64,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct LrcWord {
    pub start_time_sec: f64,
    pub end_time_sec: f64,
    pub time_tag: String,
    pub text: String,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct LrcLine {
    pub time_sec: Option<f64>,
    pub time_tag: String,
    pub text: String,
    pub words: Vec<LrcWord>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, uniffi::Record)]
pub struct ParsedLyrics {
    pub is_synced: bool,
    pub is_word_synced: bool,
    pub meta: LrcMetadata,
    pub lines: Vec<LrcLine>,
}

#[derive(Debug, Clone)]
struct InternalWord {
    start_time_sec: f64,
    end_time_sec: f64,
    time_tag: String,
    text: String,
    explicit_end: bool,
}

fn parse_time_parts(min_str: &str, sec_str: &str, frac_opt: Option<&str>, offset_ms: i64) -> f64 {
    let mins: f64 = min_str.parse().unwrap_or(0.0);
    let secs: f64 = sec_str.parse().unwrap_or(0.0);
    let frac_ms: f64 = match frac_opt {
        Some(f) if !f.is_empty() => {
            let mut padded = f.to_string();
            while padded.len() < 3 {
                padded.push('0');
            }
            padded[..3].parse::<f64>().unwrap_or(0.0) / 1000.0
        }
        _ => 0.0,
    };
    (mins * 60.0 + secs + frac_ms - (offset_ms as f64) / 1000.0).max(0.0)
}

pub fn format_time_tag(seconds: f64, angle: bool) -> String {
    let clamped = if seconds.is_finite() {
        seconds.max(0.0)
    } else {
        0.0
    };
    let mins = (clamped / 60.0).floor() as u64;
    let secs = (clamped % 60.0).floor() as u64;
    let hundredths = ((clamped - clamped.floor()) * 100.0).round() as u64;
    let (secs, hundredths) = if hundredths >= 100 {
        (secs + 1, 0)
    } else {
        (secs, hundredths)
    };
    if angle {
        format!("<{:02}:{:02}.{:02}>", mins, secs, hundredths)
    } else {
        format!("[{:02}:{:02}.{:02}]", mins, secs, hundredths)
    }
}

fn parse_inline_words(
    body_text: &str,
    line_start_time: f64,
    offset_ms: i64,
) -> Option<Vec<InternalWord>> {
    let matches: Vec<_> = ANY_INLINE_WORD_TAG_RE.captures_iter(body_text).collect();
    if matches.is_empty() {
        return None;
    }

    let raw_matches: Vec<_> = ANY_INLINE_WORD_TAG_RE.find_iter(body_text).collect();
    let mut words: Vec<InternalWord> = Vec::new();

    let prefix = &body_text[..raw_matches[0].start()];
    if !prefix.trim().is_empty() {
        words.push(InternalWord {
            start_time_sec: line_start_time,
            end_time_sec: line_start_time + 0.4,
            time_tag: format_time_tag(line_start_time, true),
            text: prefix.trim_start().to_string(),
            explicit_end: false,
        });
    }

    for i in 0..raw_matches.len() {
        let m = &raw_matches[i];
        let cap = &matches[i];
        let word_start = parse_time_parts(
            &cap[1],
            &cap[2],
            cap.get(3).map(|c| c.as_str()),
            offset_ms,
        );
        let slice_start = m.end();
        let slice_end = if i + 1 < raw_matches.len() {
            raw_matches[i + 1].start()
        } else {
            body_text.len()
        };
        let segment = &body_text[slice_start..slice_end];

        if segment.trim().is_empty() {
            if let Some(last) = words.last_mut() {
                last.end_time_sec = (last.start_time_sec + 0.05).max(word_start);
                last.explicit_end = true;
            }
            continue;
        }

        words.push(InternalWord {
            start_time_sec: word_start,
            end_time_sec: word_start + 0.4,
            time_tag: format_time_tag(word_start, true),
            text: segment.to_string(),
            explicit_end: false,
        });
    }

    if words.is_empty() {
        return None;
    }

    for i in 0..(words.len().saturating_sub(1)) {
        if !words[i].explicit_end {
            let next_start = words[i + 1].start_time_sec;
            words[i].end_time_sec = (words[i].start_time_sec + 0.06).max(next_start);
        }
    }

    Some(words)
}

#[uniffi::export]
pub fn detect_enhanced_lrc(content: String) -> bool {
    if ANGLE_TIME_TEST_RE.is_match(&content) {
        return true;
    }
    for line in content.replace("\r\n", "\n").replace('\r', "\n").lines() {
        let body = LEADING_SQUARE_TAGS_RE.replace(line, "");
        if SINGLE_SQUARE_TIME_RE.is_match(&body) {
            return true;
        }
    }
    false
}

#[uniffi::export]
pub fn parse_lrc(content: String) -> ParsedLyrics {
    let normalized = content.replace("\r\n", "\n").replace('\r', "\n");
    let mut meta = LrcMetadata {
        title: String::new(),
        artist: String::new(),
        album: String::new(),
        author: String::new(),
        offset_ms: 0,
    };

    struct PendingTimedLine {
        time_sec: f64,
        time_tag: String,
        text: String,
        words: Option<Vec<InternalWord>>,
    }

    let mut timed_lines: Vec<PendingTimedLine> = Vec::new();
    let mut plain_lines: Vec<LrcLine> = Vec::new();
    let mut has_word_sync = false;

    for raw in normalized.split('\n') {
        let trimmed = raw.trim();
        if let Some(cap) = META_TAG_RE.captures(trimmed) {
            let key = cap[1].to_ascii_lowercase();
            let val = cap[2].to_string();
            match key.as_str() {
                "ti" => meta.title = val,
                "ar" => meta.artist = val,
                "al" => meta.album = val,
                "by" => meta.author = val,
                "offset" => meta.offset_ms = val.parse::<i64>().unwrap_or(0),
                _ => {}
            }
            continue;
        }

        let leading_match = LEADING_SQUARE_TAGS_RE.find(raw);
        let leading_caps: Vec<_> = match leading_match {
            Some(m) => SINGLE_SQUARE_TIME_RE.captures_iter(m.as_str()).collect(),
            None => Vec::new(),
        };
        let body_after_leading = match leading_match {
            Some(m) => &raw[m.end()..],
            None => raw,
        };
        let inline_has_tags = ANY_INLINE_WORD_TAG_RE.is_match(body_after_leading);

        if !leading_caps.is_empty() {
            for lt in &leading_caps {
                let line_start = parse_time_parts(
                    &lt[1],
                    &lt[2],
                    lt.get(3).map(|c| c.as_str()),
                    meta.offset_ms,
                );
                let parsed_words = if inline_has_tags && leading_caps.len() == 1 {
                    parse_inline_words(body_after_leading, line_start, meta.offset_ms)
                } else {
                    None
                };

                if let Some(words) = parsed_words {
                    has_word_sync = true;
                    let joined: String = words.iter().map(|w| w.text.as_str()).collect();
                    let clean_text = MULTI_SPACE_RE.replace_all(joined.trim(), " ").to_string();
                    let effective_start = line_start.min(words[0].start_time_sec);
                    timed_lines.push(PendingTimedLine {
                        time_sec: effective_start,
                        time_tag: format_time_tag(effective_start, false),
                        text: clean_text,
                        words: Some(words),
                    });
                } else {
                    let stripped = ANY_INLINE_WORD_TAG_RE.replace_all(body_after_leading, "");
                    timed_lines.push(PendingTimedLine {
                        time_sec: line_start,
                        time_tag: format_time_tag(line_start, false),
                        text: stripped.trim().to_string(),
                        words: None,
                    });
                }
            }
        } else if inline_has_tags {
            let first_start = ANY_INLINE_WORD_TAG_RE
                .captures(body_after_leading)
                .map(|cap| {
                    parse_time_parts(
                        &cap[1],
                        &cap[2],
                        cap.get(3).map(|c| c.as_str()),
                        meta.offset_ms,
                    )
                })
                .unwrap_or(0.0);

            if let Some(words) =
                parse_inline_words(body_after_leading, first_start, meta.offset_ms)
            {
                has_word_sync = true;
                let joined: String = words.iter().map(|w| w.text.as_str()).collect();
                let clean_text = MULTI_SPACE_RE.replace_all(joined.trim(), " ").to_string();
                let start = words[0].start_time_sec;
                timed_lines.push(PendingTimedLine {
                    time_sec: start,
                    time_tag: format_time_tag(start, false),
                    text: clean_text,
                    words: Some(words),
                });
            }
        } else {
            plain_lines.push(LrcLine {
                time_sec: None,
                time_tag: String::new(),
                text: raw.to_string(),
                words: Vec::new(),
            });
        }
    }

    if !timed_lines.is_empty() {
        timed_lines.sort_by(|a, b| {
            a.time_sec
                .partial_cmp(&b.time_sec)
                .unwrap_or(std::cmp::Ordering::Equal)
        });

        let total = timed_lines.len();
        for i in 0..total {
            let next_line_time = if i + 1 < total {
                Some(timed_lines[i + 1].time_sec)
            } else {
                None
            };
            if let Some(words) = timed_lines[i].words.as_mut() {
                if let Some(last_word) = words.last_mut() {
                    if !last_word.explicit_end {
                        if let Some(nt) = next_line_time {
                            if nt > last_word.start_time_sec {
                                last_word.end_time_sec = (last_word.start_time_sec + 2.2)
                                    .min((last_word.start_time_sec + 0.22).max(nt - 0.04));
                            } else {
                                last_word.end_time_sec = last_word.start_time_sec + 1.1;
                            }
                        } else {
                            last_word.end_time_sec = last_word.start_time_sec + 1.1;
                        }
                    }
                }
            }
        }

        let lines = timed_lines
            .into_iter()
            .map(|p| LrcLine {
                time_sec: Some(p.time_sec),
                time_tag: p.time_tag,
                text: p.text,
                words: p
                    .words
                    .unwrap_or_default()
                    .into_iter()
                    .map(|w| LrcWord {
                        start_time_sec: w.start_time_sec,
                        end_time_sec: w.end_time_sec,
                        time_tag: w.time_tag,
                        text: w.text,
                    })
                    .collect(),
            })
            .collect();

        return ParsedLyrics {
            is_synced: true,
            is_word_synced: has_word_sync,
            meta,
            lines,
        };
    }

    ParsedLyrics {
        is_synced: false,
        is_word_synced: false,
        meta,
        lines: plain_lines,
    }
}

#[uniffi::export]
pub fn find_active_line_index(lines: Vec<LrcLine>, current_time_sec: f64) -> i32 {
    if lines.is_empty() {
        return -1;
    }
    let mut lo: i32 = 0;
    let mut hi: i32 = (lines.len() as i32) - 1;
    let mut ans: i32 = -1;

    while lo <= hi {
        let mid = lo + (hi - lo) / 2;
        if let Some(t) = lines[mid as usize].time_sec {
            if t <= current_time_sec + 0.02 {
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        } else {
            break;
        }
    }
    ans
}

#[uniffi::export]
pub fn strip_lrc_timestamps(content: String) -> String {
    content
        .replace("\r\n", "\n")
        .replace('\r', "\n")
        .lines()
        .filter(|line| !META_TAG_RE.is_match(line.trim()))
        .map(|line| {
            let no_tags = ANY_INLINE_WORD_TAG_RE.replace_all(line, "");
            MULTI_SPACE_RE.replace_all(no_tags.trim(), " ").to_string()
        })
        .collect::<Vec<_>>()
        .join("\n")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_standard_lrc_with_metadata_and_multitag_chorus() {
        let lrc = "\
[ti:Canción de Prueba]
[ar:Unheard]
[al:Fase 1]
[offset:500]
[00:10.50][00:30.50] Estribillo compartido
[00:20.00] Verso intermedio";

        let parsed = parse_lrc(lrc.to_string());
        assert!(parsed.is_synced);
        assert!(!parsed.is_word_synced);
        assert_eq!(parsed.meta.title, "Canción de Prueba");
        assert_eq!(parsed.meta.artist, "Unheard");
        assert_eq!(parsed.meta.offset_ms, 500);
        assert_eq!(parsed.lines.len(), 3);

        // 10.50s - 0.50s offset = 10.00s
        assert!((parsed.lines[0].time_sec.unwrap() - 10.0).abs() < 1e-4);
        assert_eq!(parsed.lines[0].text, "Estribillo compartido");
        assert!((parsed.lines[1].time_sec.unwrap() - 19.5).abs() < 1e-4);
        assert_eq!(parsed.lines[1].text, "Verso intermedio");
        assert!((parsed.lines[2].time_sec.unwrap() - 30.0).abs() < 1e-4);

        assert_eq!(find_active_line_index(parsed.lines.clone(), 5.0), -1);
        assert_eq!(find_active_line_index(parsed.lines.clone(), 12.0), 0);
        assert_eq!(find_active_line_index(parsed.lines.clone(), 19.6), 1);
        assert_eq!(find_active_line_index(parsed.lines, 45.0), 2);
    }

    #[test]
    fn parses_enhanced_angle_bracket_word_by_word_and_trailing_end_tag() {
        let lrc = "\
[00:05.00] <00:05.00>Simple, <00:05.60>para <00:06.10>Todos<00:07.25>
[00:08.00] Просто <00:08.55>для <00:09.10>Каждого";

        assert!(detect_enhanced_lrc(lrc.to_string()));
        let parsed = parse_lrc(lrc.to_string());
        assert!(parsed.is_synced);
        assert!(parsed.is_word_synced);
        assert_eq!(parsed.lines.len(), 2);

        let w1 = &parsed.lines[0].words;
        assert_eq!(w1.len(), 3);
        assert_eq!(w1[0].text, "Simple, ");
        assert!((w1[0].start_time_sec - 5.0).abs() < 1e-4);
        assert!((w1[0].end_time_sec - 5.6).abs() < 1e-4);
        assert_eq!(w1[2].text, "Todos");
        assert!((w1[2].end_time_sec - 7.25).abs() < 1e-4);

        // Second line tests leading untagged word + Cyrillic UTF-8 tokens
        let w2 = &parsed.lines[1].words;
        assert_eq!(w2.len(), 3);
        assert_eq!(w2[0].text, "Просто ");
        assert!((w2[0].start_time_sec - 8.0).abs() < 1e-4);
        assert_eq!(w2[2].text, "Каждого");
    }

    #[test]
    fn parses_inline_square_bracket_word_by_word() {
        let lrc = "[00:12.00]One [00:12.40]two [00:12.80]three";
        assert!(detect_enhanced_lrc(lrc.to_string()));
        let parsed = parse_lrc(lrc.to_string());
        assert!(parsed.is_word_synced);
        assert_eq!(parsed.lines[0].words.len(), 3);
        assert_eq!(parsed.lines[0].text, "One two three");
        assert_eq!(strip_lrc_timestamps(lrc.to_string()), "One two three");
    }
}
