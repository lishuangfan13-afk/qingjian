//! App 词库设置的 JNI 入口，不需要输入会话。

use std::panic::catch_unwind;
use std::path::Path;

use ::jni::JNIEnv;
use ::jni::objects::{JObject, JString};
use ::jni::sys::jstring;

/// 先按请求导入或删除词库，再返回随包及已导入的词库列表；出错返回 null。
#[unsafe(no_mangle)]
pub extern "system" fn Java_app_qingjian_inputmethod_core_Native_dictionaries<'local>(
    mut env: JNIEnv<'local>,
    _this: JObject<'local>,
    data_dir: JString<'local>,
    user_dir: JString<'local>,
    request: JString<'local>,
) -> jstring {
    let (Ok(data_dir), Ok(user_dir), Ok(request)) = (
        env.get_string(&data_dir).map(String::from),
        env.get_string(&user_dir).map(String::from),
        env.get_string(&request).map(String::from),
    ) else {
        return std::ptr::null_mut();
    };
    let Ok(json) = catch_unwind(|| {
        crate::store::dictionaries::dictionaries_json(
            Path::new(&data_dir),
            Path::new(&user_dir),
            &request,
        )
    }) else {
        return std::ptr::null_mut();
    };
    env.new_string(json)
        .map(JString::into_raw)
        .unwrap_or(std::ptr::null_mut())
}
