//! 用随包的小型语境模型给语音同音词候选评分，只处理本次识别文本。

use std::collections::HashMap;
use std::path::Path;

use qingjian_core::sentence::is_han;
use qingjian_core::zhuyin::tone;
use qingjian_dictionary::{Dictionary, SyllablePattern};
use qingjian_neural::CharScorer;

const MAX_RUN: usize = 24;
const MAX_SCORED_RUNS: usize = 2;
const MAX_CANDIDATES: usize = 5;
const MIN_SCORE_GAIN: f64 = 4.0;
const MIN_SCORE_LEAD: f64 = 1.0;

pub(crate) struct VoiceCorrector {
    model: CharScorer,
    dictionaries: Vec<Dictionary>,
}

#[cfg(test)]
mod tests {
    use std::path::Path;
    use std::time::Instant;

    use super::VoiceCorrector;

    #[test]
    #[ignore = "requires the bundled dictionary and voice-context.qjm"]
    fn bundled_model_repairs_homophones_and_keeps_numbers_and_english() {
        let dir = std::env::var("QINGJIAN_VOICE_TEST_DATA").expect("set QINGJIAN_VOICE_TEST_DATA");
        let started = Instant::now();
        let corrector = VoiceCorrector::load(Path::new(&dir)).expect("load packaged model");
        eprintln!("load: {:?}", started.elapsed());
        let cases = [
            ("把学习绿降到万分之一。", "把学习率降到万分之一。"),
            ("测一下天线的组抗。", "测一下天线的阻抗。"),
            (
                "把学习率调到 0.001，再跑 CPU 版本。",
                "把学习率调到 0.001，再跑 CPU 版本。",
            ),
            ("The meeting is at 12:30.", "The meeting is at 12:30."),
            (
                "今天和王小明一起测试阻抗匹配。",
                "今天和王小明一起测试阻抗匹配。",
            ),
        ];
        let mut mismatches = Vec::new();
        for (input, expected) in cases {
            let started = Instant::now();
            let result = corrector.correct(input);
            eprintln!("{input} => {result} ({:?})", started.elapsed());
            if result != expected {
                mismatches.push((result, expected));
            }
        }
        assert!(mismatches.is_empty(), "{mismatches:?}");
    }
}

impl VoiceCorrector {
    pub(crate) fn load(dir: &Path) -> Option<Self> {
        let model = CharScorer::load(&dir.join("voice-context.qjm")).ok()?;
        let mut dictionaries = vec![Dictionary::from_path(dir.join("dict.qj")).ok()?];
        for field in ["ai", "electronics", "physics", "astronomy", "biology"] {
            let path = dir.join("dicts").join(format!("science-{field}.tsv"));
            if let Ok(dictionary) = Dictionary::from_path(path) {
                dictionaries.push(dictionary);
            }
        }
        Some(Self {
            model,
            dictionaries,
        })
    }

    pub(crate) fn correct(&self, text: &str) -> String {
        let mut output = String::with_capacity(text.len());
        let mut budget = MAX_SCORED_RUNS;
        for part in text.split_inclusive(|ch: char| !is_han(ch)) {
            let run = part.trim_end_matches(|ch: char| !is_han(ch));
            let chars = run.chars().collect::<Vec<_>>();
            let corrected = if budget > 0 && (4..=MAX_RUN).contains(&chars.len()) {
                self.correct_run(run, &chars, &mut budget)
            } else {
                None
            };
            output.push_str(corrected.as_deref().unwrap_or(run));
            output.push_str(&part[run.len()..]);
        }
        output
    }

    fn correct_run(&self, original: &str, chars: &[char], budget: &mut usize) -> Option<String> {
        let readings: Vec<_> = chars
            .iter()
            .map(|&ch| tone::readings(ch).into_iter().next())
            .collect::<Option<_>>()?;
        let mut alternatives = HashMap::<(usize, char), (usize, u32)>::new();
        for start in 0..chars.len() - 1 {
            for width in 2..=(chars.len() - start).min(4) {
                let end = start + width;
                let span: String = chars[start..end].iter().collect();
                let pattern: Vec<_> = readings[start..end]
                    .iter()
                    .map(|reading| SyllablePattern::complete(reading))
                    .collect();
                let hits: Vec<_> = self
                    .dictionaries
                    .iter()
                    .flat_map(|dictionary| dictionary.lookup_exact(&pattern))
                    .collect();
                if hits.iter().any(|hit| hit.text == span) {
                    continue;
                }
                for hit in hits {
                    let replacement = hit.text.chars().collect::<Vec<_>>();
                    if replacement.len() != width {
                        continue;
                    }
                    let mut diffs = chars[start..end]
                        .iter()
                        .zip(&replacement)
                        .enumerate()
                        .filter(|(_, (a, b))| a != b);
                    let Some((index, (_, &ch))) = diffs.next() else {
                        continue;
                    };
                    let position = start + index;
                    if diffs.next().is_some() || !is_han(ch) {
                        continue;
                    }
                    let original_tone = tone::usual(chars[position], readings[position]);
                    let replacement_tone = match hit.tones.get(index) {
                        0 => tone::usual(ch, readings[position]),
                        value => value,
                    };
                    if original_tone == 0 || replacement_tone != original_tone {
                        continue;
                    }
                    let rank = alternatives.entry((position, ch)).or_default();
                    *rank = (*rank).max((width, hit.frequency));
                }
            }
        }
        let mut ranked: Vec<_> = alternatives.into_iter().collect();
        ranked.sort_unstable_by(|(edit_a, rank_a), (edit_b, rank_b)| {
            rank_b.cmp(rank_a).then_with(|| edit_a.cmp(edit_b))
        });
        let mut candidates = vec![original.to_owned()];
        for ((index, ch), _) in ranked.into_iter().take(MAX_CANDIDATES) {
            let mut changed = chars.to_vec();
            changed[index] = ch;
            candidates.push(changed.iter().collect());
        }
        if candidates.len() < 2 {
            return None;
        }
        candidates.retain(|text| self.model.vocab().knows(text));
        if candidates.len() < 2 || candidates.first().is_none_or(|text| text != original) {
            return None;
        }
        *budget -= 1;
        let keys = readings.concat();
        let texts: Vec<&str> = candidates.iter().map(String::as_str).collect();
        let scores = self.model.score_p2c_once(&keys, &texts).ok()?;
        let mut ranked: Vec<_> = scores.iter().copied().enumerate().collect();
        ranked.sort_unstable_by(|(_, a), (_, b)| b.total_cmp(a));
        let [(index, best), (_, next), ..] = ranked.as_slice() else {
            return None;
        };
        if *index == 0
            || !best.is_finite()
            || !next.is_finite()
            || best - scores[0] < MIN_SCORE_GAIN
            || best - next < MIN_SCORE_LEAD
        {
            return None;
        }
        Some(candidates.swap_remove(*index))
    }
}
