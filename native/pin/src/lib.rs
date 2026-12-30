use jni::{
    objects::{JByteArray, JObject},
    sys::{jbyteArray, jint},
    JNIEnv,
};
use pbkdf2::pbkdf2_hmac;
use sha2::Sha256;
use zeroize::Zeroizing;

// Match PinCrypto's ASCII PIN encoding. No secrets are retained between calls.
#[no_mangle]
pub extern "system" fn Java_dev_mydiary_data_local_PinCrypto_nativeKey(
    env: JNIEnv,
    _this: JObject,
    pin: JByteArray,
    salt: JByteArray,
    rounds: jint,
) -> jbyteArray {
    let len = match env.get_array_length(&pin) {
        Ok(n @ 4..=6) => n as usize,
        _ => return std::ptr::null_mut(),
    };
    if rounds <= 0 || env.get_array_length(&salt).ok() != Some(16) {
        return std::ptr::null_mut();
    }
    let mut password = Zeroizing::new([0i8; 6]);
    let mut nonce = [0i8; 16];
    if env
        .get_byte_array_region(&pin, 0, &mut password[..len])
        .is_err()
        || env.get_byte_array_region(&salt, 0, &mut nonce).is_err()
    {
        return std::ptr::null_mut();
    }
    let digits = Zeroizing::new((*password).map(|v| v as u8));
    let mut key = Zeroizing::new([0u8; 32]);
    pbkdf2_hmac::<Sha256>(
        &digits[..len],
        &nonce.map(|v| v as u8),
        rounds as u32,
        &mut *key,
    );
    env.byte_array_from_slice(&*key)
        .map(|array| array.into_raw())
        .unwrap_or(std::ptr::null_mut())
}
mod backup;
