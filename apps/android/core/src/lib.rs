//! Android 输入法的 Rust 侧：装配 Engine、把软键盘的操作翻成 Engine 调用、经 JNI 交给 Kotlin 壳。
//!
//! Android 的输入法跑在自己的进程里，没有 Server / 薄壳之分，Engine 直接装在这个 `.so` 里。

mod appearance;
mod assembly;
mod error;
mod frame;
mod handle;
mod jni;
mod options;
mod session;
mod store;
mod strip;
mod voice_correction;

pub use assembly::assemble;
pub use error::AndroidError;
pub use frame::{Frame, FrameCandidate, FrameSense};
pub use options::InputOptions;
pub use session::Session;
pub use store::{
    CatalogSection, Choice, DictionaryEntry, DictionaryPage, DictionaryRequest, SettingChoices,
    ShuangpinChoice, ShuangpinKeycap, catalog, dictionaries, setting_choices, shuangpin_choices,
    shuangpin_keycaps,
};
pub use strip::{StripHit, StripMeta, StripPainter};
