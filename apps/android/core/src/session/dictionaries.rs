//! 附加词库：设置里开着的随包领域词库与导入的词库挂到 Engine 上，文件或开关变了才重挂。

use std::path::Path;
use std::time::SystemTime;

use qingjian_dictionary::{Dictionary, GENERAL_DICTIONARY};

use super::Session;
use crate::options::InputOptions;
use crate::store::dictionaries::{domain_files, files, imported_dir};

/// 挂着的一本：路径、修改时间、大小。同名重新导入时间与大小会变，据此重挂。
pub(super) type Mounted = (std::path::PathBuf, Option<SystemTime>, u64);

impl Session {
    /// 交设置时调：按开关列出该挂的文件，与上次挂的一样就不动；坏文件只记日志、跳过。
    pub(super) fn sync_dictionaries(&mut self, options: &InputOptions) {
        // 通用词库缺省开启，其他领域词库按用户选择挂载。
        let domains = domain_files(&self.data_dir).into_iter().filter(|(id, _)| {
            if id == GENERAL_DICTIONARY {
                !options.disabled_dictionaries.iter().any(|d| d == id)
            } else {
                options.domains.iter().any(|d| d == id)
            }
        });
        let imported = files(&imported_dir(&self.user_dir))
            .into_iter()
            .filter(|(id, _)| !options.disabled_dictionaries.iter().any(|d| d == id));
        let wanted: Vec<Mounted> = domains
            .chain(imported)
            .map(|(_, path)| {
                let metadata = std::fs::metadata(&path).ok();
                let modified = metadata.as_ref().and_then(|m| m.modified().ok());
                let len = metadata.map_or(0, |m| m.len());
                (path, modified, len)
            })
            .collect();
        if wanted == self.dictionaries {
            return;
        }
        let loaded: Vec<Dictionary> = wanted
            .iter()
            .filter_map(|(path, ..)| {
                let mut dictionary = open(path)?;
                let general = path.file_stem().is_some_and(|s| s == GENERAL_DICTIONARY);
                dictionary.set_secondary(general);
                Some(dictionary)
            })
            .collect();
        tracing::info!(count = loaded.len(), "Mounted extra dictionaries");
        self.engine.set_extra_dictionaries(loaded);
        self.engine.set_blocked_words(options.blocked.clone());
        self.dictionaries = wanted;
    }
}

fn open(path: &Path) -> Option<Dictionary> {
    Dictionary::from_path(path)
        .inspect_err(|error| {
            tracing::warn!(%error, file = %path.display(), "Skipping unreadable extra dictionary");
        })
        .ok()
}

#[cfg(test)]
mod tests {
    use std::path::{Path, PathBuf};

    use qingjian_core::Engine;
    use qingjian_dictionary::Dictionary;

    use crate::options::InputOptions;
    use crate::store::dictionaries::{DictionaryRequest, dictionaries};

    use super::Session;

    #[test]
    fn bundled_science_dictionaries_are_listed_and_can_be_turned_off() {
        let data_dir = Path::new(env!("CARGO_MANIFEST_DIR")).join("../app/src/main/assets/data");
        let user_dir = data_dir.join("no-user-data");
        let cases = [
            ("science-ai", "人工智能", "tiduxiajiang", "梯度下降"),
            ("science-electronics", "电子信息", "suoxianghuan", "锁相环"),
            ("science-physics", "物理", "liangzijiuchan", "量子纠缠"),
            ("science-astronomy", "天文", "yinlitoujing", "引力透镜"),
            ("science-biology", "生物", "xianliti", "线粒体"),
        ];
        let page = dictionaries(&data_dir, &user_dir, &DictionaryRequest::default());
        for (id, label, ..) in cases {
            assert!(
                page.domains
                    .iter()
                    .any(|entry| entry.id == id && entry.name == label && entry.entries >= 50),
                "Missing bundled dictionary {id}",
            );
        }

        let engine = Engine::new(Dictionary::parse("的\tde\t100000\n").unwrap());
        let mut session = Session::new(engine, PathBuf::new(), data_dir, user_dir);
        let mut options: InputOptions = serde_json::from_value(serde_json::json!({
            "full_width_punctuation": true,
            "english_in_chinese": false,
            "chinese_first": true,
            "learning_language": "off"
        }))
        .unwrap();
        session.set_options(&options);
        for (id, _, pinyin, term) in cases {
            assert!(options.domains.iter().any(|selected| selected == id));
            assert!(
                has_candidate(&mut session, pinyin, term),
                "Missing candidate {term}"
            );
            options.domains.retain(|selected| selected != id);
            session.reset();
            session.set_options(&options);
            assert!(
                !has_candidate(&mut session, pinyin, term),
                "Unexpected candidate {term}"
            );
        }
    }

    fn has_candidate(session: &mut Session, pinyin: &str, term: &str) -> bool {
        session.reset();
        pinyin
            .chars()
            .map(|letter| session.push(letter))
            .last()
            .unwrap()
            .candidates
            .iter()
            .any(|candidate| candidate.text == term)
    }
}
