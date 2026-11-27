//! 随包面板目录和表情肤色的出口，不需要输入会话。

use std::panic::catch_unwind;

use ::jni::JNIEnv;
use ::jni::objects::{JObject, JString};
use ::jni::sys::jstring;

/// [`crate::CatalogSection`] 列表的 JSON；出错返回 null，壳把面板留空。
#[unsafe(no_mangle)]
pub extern "system" fn Java_app_qingjian_inputmethod_core_Native_panelCatalog<'local>(
    env: JNIEnv<'local>,
    _this: JObject<'local>,
) -> jstring {
    let Ok(json) = catch_unwind(crate::store::catalog::catalog_json) else {
        tracing::error!("取面板目录时 panic");
        return std::ptr::null_mut();
    };
    env.new_string(json)
        .map(JString::into_raw)
        .unwrap_or(std::ptr::null_mut())
}

/// 一个 emoji 的五档肤色（JSON 数组，浅到深）；不能接肤色的是空数组。壳长按表情时取。
#[unsafe(no_mangle)]
pub extern "system" fn Java_app_qingjian_inputmethod_core_Native_skinTones<'local>(
    mut env: JNIEnv<'local>,
    _this: JObject<'local>,
    text: JString<'local>,
) -> jstring {
    let Ok(text) = env.get_string(&text).map(String::from) else {
        return std::ptr::null_mut();
    };
    let Ok(tones) = catch_unwind(|| qingjian_core::skin_tone_variants(&text)) else {
        return std::ptr::null_mut();
    };
    let json = serde_json::to_string(&tones).expect("字符串列表总能序列化");
    env.new_string(json)
        .map(JString::into_raw)
        .unwrap_or(std::ptr::null_mut())
}
