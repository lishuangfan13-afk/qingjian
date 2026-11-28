//! 离线语音识别文本的上屏入口。

use ::jni::JNIEnv;
use ::jni::objects::{JObject, JString};
use ::jni::sys::{jlong, jstring};
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::path::Path;

use crate::voice_correction::VoiceCorrector;

use super::frame;

/// 独立于键盘 Engine，只在语音识别线程使用。
#[unsafe(no_mangle)]
pub extern "system" fn Java_app_qingjian_inputmethod_core_Native_createVoiceCorrector<'local>(
    mut env: JNIEnv<'local>,
    _this: JObject<'local>,
    dir: JString<'local>,
) -> jlong {
    let Ok(dir) = env.get_string(&dir).map(String::from) else {
        return 0;
    };
    catch_unwind(|| VoiceCorrector::load(Path::new(&dir)))
        .ok()
        .flatten()
        .map_or(0, |corrector| Box::into_raw(Box::new(corrector)) as jlong)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_app_qingjian_inputmethod_core_Native_correctVoice<'local>(
    mut env: JNIEnv<'local>,
    _this: JObject<'local>,
    handle: jlong,
    text: JString<'local>,
) -> jstring {
    let Ok(text) = env.get_string(&text).map(String::from) else {
        return std::ptr::null_mut();
    };
    if handle == 0 {
        return std::ptr::null_mut();
    }
    // SAFETY: 句柄只在识别线程创建、使用和销毁。
    let corrector = unsafe { &*(handle as *const VoiceCorrector) };
    catch_unwind(AssertUnwindSafe(|| corrector.correct(&text)))
        .ok()
        .and_then(|result| env.new_string(result).ok())
        .map_or(std::ptr::null_mut(), JString::into_raw)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_app_qingjian_inputmethod_core_Native_destroyVoiceCorrector<'local>(
    _env: JNIEnv<'local>,
    _this: JObject<'local>,
    handle: jlong,
) {
    if handle != 0 {
        // SAFETY: 句柄来自 createVoiceCorrector，由识别线程销毁一次。
        let corrector = unsafe { Box::from_raw(handle as *mut VoiceCorrector) };
        let _ = catch_unwind(AssertUnwindSafe(|| drop(corrector)));
    }
}

/// 识别出的一段文字上屏，回上屏之后的一帧。
#[unsafe(no_mangle)]
pub extern "system" fn Java_app_qingjian_inputmethod_core_Native_commitVoice<'local>(
    mut env: JNIEnv<'local>,
    _this: JObject<'local>,
    handle: jlong,
    text: JString<'local>,
) -> jstring {
    let Ok(text) = env.get_string(&text).map(String::from) else {
        return std::ptr::null_mut();
    };
    frame(env, handle, |session| session.commit_voice(&text))
}
