//! 离线语音识别结果经会话上屏。
use std::path::Path;

use qingjian_android::Session;
use qingjian_core::Engine;
use qingjian_dictionary::Dictionary;

fn sample(name: &str) -> std::path::PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../../../assets/sample")
        .join(name)
}

fn session() -> Session {
    let engine = Engine::new(Dictionary::from_path(sample("dict.tsv")).unwrap());
    let user_dir = std::env::temp_dir().join(format!("qingjian-voice-{}", std::process::id()));
    Session::new(engine, sample("wubi86.tsv"), sample(""), user_dir)
}

#[test]
fn voice_text_commits_through_the_session() {
    let mut session = session();
    let frame = session.commit_voice("你好");
    assert_eq!(frame.commit, "你好");
    assert!(frame.preedit.is_empty());
}

/// 组句中来了语音（壳没先落下）：敲的字母原样落在识别结果前面，组句清空。
#[test]
fn voice_text_settles_the_composition_first() {
    let mut session = session();
    session.push('n');
    session.push('i');
    let frame = session.commit_voice("你好");
    assert_eq!(frame.commit, "ni你好");
    assert!(frame.preedit.is_empty());
    assert!(frame.candidates.is_empty());
}
