//! 不经输入会话的数据出口：随包面板目录、词库、键盘设置选项与双拼方案。

pub(crate) mod catalog;
pub(crate) mod dictionaries;
mod settings;
mod shuangpin;

pub use catalog::{CatalogSection, catalog};
pub use dictionaries::{DictionaryEntry, DictionaryPage, DictionaryRequest, dictionaries};
pub use settings::{Choice, SettingChoices, setting_choices};
pub use shuangpin::{ShuangpinChoice, ShuangpinKeycap, shuangpin_choices, shuangpin_keycaps};
