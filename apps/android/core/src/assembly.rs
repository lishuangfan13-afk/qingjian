//! 装配离线 Android Engine：随包词库、词语释义与语言模型只读，输入记录不接入引擎。
//!
//! `data_dir` 是壳从 APK assets 解出来的随包数据目录（`.qj` 要 mmap，必须是真文件），

use std::path::{Path, PathBuf};
use std::time::Instant;

use qingjian_core::{EmojiTable, Engine, Language, Translator};
use qingjian_dictionary::{Dictionary, WordList};
use qingjian_lm::BigramModel;
use qingjian_translate::Glossary;

use crate::error::AndroidError;

pub fn assemble(data_dir: &Path, _user_dir: &Path) -> Result<Engine, AndroidError> {
    let started = Instant::now();
    let dictionary = Dictionary::from_path(packed_or_tsv(data_dir, "dict"))?;
    tracing::info!(
        entries = dictionary.len(),
        dictionary_ms = started.elapsed().as_millis(),
        "Bundled dictionary loaded"
    );
    // Engine 默认的 Learner、UsageMeter、VocabularyTracker 和 InputLogger 均不存输入。
    let mut engine = Engine::new(dictionary);
    engine.set_learning(false);
    engine.set_auto_phrase(false, 2);
    // 学习语言的释义表不在这里装：壳接着交设置（`Session::set_options`），按那里的学习语言装
    let english_glossary = glossary_path(data_dir, Language::Chinese);
    if english_glossary.is_file() {
        match Glossary::from_path(Language::Chinese, &english_glossary) {
            Ok(glossary) => engine = engine.with_english_translator(Box::new(glossary)),
            Err(error) => tracing::warn!(%error, "英→中释义表加载失败"),
        }
    }
    let english = packed_or_tsv(data_dir, "english");
    if english.is_file() {
        match WordList::from_path(&english) {
            Ok(words) => engine = engine.with_english(words),
            Err(error) => tracing::warn!(%error, "英文词表加载失败"),
        }
    }
    if let Some(table) = load_emoji(data_dir) {
        engine = engine.with_emoji(table);
    }
    let model = data_dir.join("lm.qj");
    if model.is_file() {
        let started = Instant::now();
        match BigramModel::from_path(&model) {
            Ok(model) => {
                tracing::info!(load_ms = started.elapsed().as_millis(), "语言模型已加载");
                engine = engine.with_language_model(Box::new(model));
            }
            Err(error) => tracing::warn!(%error, "语言模型加载失败，使用词频整句"),
        }
    }
    Ok(engine)
}

/// 只读随包释义表。没有这门语言的表或装不上返回 `None`。
pub(crate) fn load_translator(data_dir: &Path, language: Language) -> Option<Box<dyn Translator>> {
    let path = glossary_path(data_dir, language);
    if !path.is_file() {
        tracing::warn!(language = language.code(), "没有这门语言的释义表");
        return None;
    }
    match Glossary::from_path(language, &path) {
        Ok(bundled) => Some(Box::new(bundled)),
        Err(error) => {
            tracing::warn!(%error, language = language.code(), "释义表加载失败");
            None
        }
    }
}

/// `.qj` 优先，没有就用同名 TSV（开发时随包的是 assets/sample/ 样例）。
fn glossary_path(data_dir: &Path, language: Language) -> PathBuf {
    packed_or_tsv(data_dir, &format!("glossary-{}", language.code()))
}

fn packed_or_tsv(data_dir: &Path, stem: &str) -> PathBuf {
    let packed = data_dir.join(format!("{stem}.qj"));
    if packed.is_file() {
        packed
    } else {
        data_dir.join(format!("{stem}.tsv"))
    }
}

/// 几张 emoji 表合成一张；坏的跳过。
fn load_emoji(data_dir: &Path) -> Option<EmojiTable> {
    let mut merged: Option<EmojiTable> = None;
    for name in ["emoji-zh.tsv", "emoji-en.tsv"] {
        let path = data_dir.join(name);
        if !path.is_file() {
            continue;
        }
        match EmojiTable::from_path(&path) {
            Ok(table) => match &mut merged {
                Some(all) => all.merge(table),
                None => merged = Some(table),
            },
            Err(error) => tracing::warn!(%error, path = %path.display(), "emoji 表加载失败，跳过"),
        }
    }
    merged
}
