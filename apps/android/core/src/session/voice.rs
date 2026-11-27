//! 把离线识别出的文本经 Core 上屏。

use super::Session;
use crate::frame::Frame;

impl Session {
    /// 识别出的一段文字上屏：Core 按设置转繁体。组句中（壳没先落下）把敲的字母原样落在前面。
    pub fn commit_voice(&mut self, text: &str) -> Frame {
        let mut commit = if self.engine.composition().is_empty() {
            String::new()
        } else {
            self.engine.take_raw()
        };
        if let Some(kana) = &mut self.kana {
            commit.push_str(&kana.hiragana());
            kana.clear();
        }
        commit.push_str(&self.engine.commit_voice(text));
        self.refresh(commit)
    }
}
