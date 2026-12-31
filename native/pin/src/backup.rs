//! My diary v1. RustCrypto STREAM-BE32 authenticates record order and the final flag.
use argon2::{Algorithm, Argon2, Block, Params, Version};
use chacha20poly1305::{
    aead::stream::{DecryptorBE32, EncryptorBE32},
    XChaCha20Poly1305,
};
use jni::{
    objects::{JByteArray, JObject, JString},
    sys::{jboolean, jbyteArray},
    JNIEnv,
};
use std::{
    fs::File,
    io::{Read, Write},
};
use zeroize::Zeroizing;

const MAGIC: &[u8; 8] = b"MYDIARY\x01";
// Keep record numbers within the STREAM-BE32 range even on 32-bit phones.
const MAX: u64 = (u32::MAX as u64) * CHUNK as u64;
const CHUNK: usize = 256 * 1024;
const HEADER: usize = 8 + 16 + 19 + 8;
type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;

fn derive(password: &[u8], salt: &[u8]) -> Result<Zeroizing<[u8; 32]>> {
    if password.is_empty() || password.len() > 1024 || salt.len() != 16 {
        return Err("length".into());
    }
    let params = Params::new(65536, 3, 1, Some(32)).map_err(|_| "parameters")?;
    let mut blocks = Vec::new();
    blocks.try_reserve_exact(params.block_count())?;
    blocks.resize(params.block_count(), Block::default());
    let mut memory = Zeroizing::new(blocks);
    let mut key = Zeroizing::new([0u8; 32]);
    Argon2::new(Algorithm::Argon2id, Version::V0x13, params)
        .hash_password_into_with_memory(password, salt, &mut *key, &mut *memory)
        .map_err(|_| "derivation")?;
    Ok(key)
}

fn process(
    mut src: impl Read,
    mut dst: impl Write,
    size: u64,
    material: &[u8],
    seal: bool,
    mut tick: impl FnMut(u64, u64) -> bool,
) -> Result<()> {
    let mut header = [0u8; HEADER];
    let derived;
    let key = if seal {
        if material.len() != 48 || !(4096..=MAX).contains(&size) {
            return Err("size".into());
        }
        header[..8].copy_from_slice(MAGIC);
        header[8..24].copy_from_slice(&material[..16]);
        getrandom::getrandom(&mut header[24..43]).map_err(|_| "random")?;
        header[43..].copy_from_slice(&size.to_be_bytes());
        dst.write_all(&header)?;
        &material[16..]
    } else {
        src.read_exact(&mut header)?;
        if &header[..8] != MAGIC {
            return Err("format".into());
        }
        let len = u64::from_be_bytes(header[43..].try_into()?);
        if !(4096..=MAX).contains(&len)
            || size != HEADER as u64 + len + 16 * len.div_ceil(CHUNK as u64)
        {
            return Err("length".into());
        }
        derived = derive(material, &header[8..24])?;
        &derived[..]
    };
    let length = u64::from_be_bytes(header[43..].try_into()?);
    let mut left = length;
    let mut buf = Zeroizing::new(Vec::with_capacity(CHUNK + 16));
    // Plaintext here is itself a SQLCipher file. No journal text is decoded.
    macro_rules! transfer {
        ($stream:ty,$extra:expr,$next:ident,$last:ident) => {{
            let mut stream = <$stream>::new(key.into(), (&header[24..43]).into());
            loop {
                if !tick(length - left, length) {
                    return Err("cancelled".into());
                }
                let n = left.min(CHUNK as u64) as usize;
                buf.resize(n + $extra, 0);
                src.read_exact(&mut buf)?;
                left -= n as u64;
                if left == 0 {
                    stream
                        .$last(&header, &mut *buf)
                        .map_err(|_| "authentication")?;
                    if src.read(&mut [0u8])? != 0 {
                        return Err("trailing bytes".into());
                    }
                    dst.write_all(&buf)?;
                    break;
                }
                stream
                    .$next(&header, &mut *buf)
                    .map_err(|_| "authentication")?;
                dst.write_all(&buf)?;
            }
        }};
    }
    if seal {
        transfer!(
            EncryptorBE32<XChaCha20Poly1305>,
            0,
            encrypt_next_in_place,
            encrypt_last_in_place
        )
    } else {
        transfer!(
            DecryptorBE32<XChaCha20Poly1305>,
            16,
            decrypt_next_in_place,
            decrypt_last_in_place
        )
    }
    dst.flush()?;
    if !tick(length, length) {
        return Err("cancelled".into());
    }
    Ok(())
}

#[no_mangle]
pub extern "system" fn Java_dev_mydiary_data_local_BackupCrypto_deriveKey(
    env: JNIEnv,
    _: JObject,
    password: JByteArray,
    salt: JByteArray,
) -> jbyteArray {
    let result = (|| -> Result<_> {
        let password = Zeroizing::new(env.convert_byte_array(password)?);
        let salt = env.convert_byte_array(salt)?;
        let key = derive(&password, &salt)?;
        Ok(env.byte_array_from_slice(&*key)?.into_raw())
    })();
    result.unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_dev_mydiary_data_local_BackupCrypto_transform(
    mut env: JNIEnv,
    _: JObject,
    input: JString,
    output: JString,
    secret: JByteArray,
    seal: jboolean,
    meter: JObject,
) -> jboolean {
    let result = (|| -> Result<()> {
        let src = File::open(String::from(env.get_string(&input)?))?;
        let size = src.metadata()?.len();
        let dst = File::create(String::from(env.get_string(&output)?))?;
        let secret = Zeroizing::new(env.convert_byte_array(secret)?);
        process(src, &dst, size, &secret, seal != 0, |done, total| {
            env.call_method(
                &meter,
                "tick",
                "(JJ)Z",
                &[(done as i64).into(), (total as i64).into()],
            )
            .and_then(|v| v.z())
            .unwrap_or(false)
        })?;
        dst.sync_all()?;
        Ok(())
    })();
    result.is_ok() as jboolean
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn authenticated_stream() {
        let pass = "Мой тестовый пароль".as_bytes();
        let mut profile = vec![42; 16];
        profile.extend_from_slice(&*derive(pass, &profile).unwrap());
        for size in [4096, CHUNK, CHUNK * 2 + 4096] {
            let input = vec![17u8; size];
            let seal = || {
                let mut dst = Vec::new();
                process(&input[..], &mut dst, size as u64, &profile, true, |_, _| {
                    true
                })
                .unwrap();
                dst
            };
            let open = |bytes: &[u8], pw: &[u8]| {
                let mut dst = Vec::new();
                process(bytes, &mut dst, bytes.len() as u64, pw, false, |_, _| true).map(|_| dst)
            };
            let mut file = seal();
            assert_ne!(file, seal());
            assert_eq!(open(&file, pass).unwrap(), input);
            assert!(open(&file[..file.len() - 1], pass).is_err());
            file.push(0);
            assert!(open(&file, pass).is_err());
            file.pop();
            if size > CHUNK {
                assert!(open(&file, b"wrong").is_err());
                for pos in [0, 10, 30, HEADER + 2, file.len() - 1] {
                    file[pos] ^= 1;
                    assert!(open(&file, pass).is_err());
                    file[pos] ^= 1;
                }
                let (a, b) = file[HEADER..].split_at_mut(CHUNK + 16);
                a.swap_with_slice(&mut b[..CHUNK + 16]);
                assert!(open(&file, pass).is_err());
            }
        }
    }

    #[test]
    #[ignore = "needs 5.1 GiB free"]
    fn multi_gib_roundtrip() -> Result<()> {
        use std::io::{self, Seek};
        struct Pattern(u64);
        fn byte(i: u64) -> u8 {
            (i ^ (i >> 18) ^ (i >> 32)) as u8
        }
        impl Read for Pattern {
            fn read(&mut self, b: &mut [u8]) -> io::Result<usize> {
                let n = b.len().min(self.0.min(CHUNK as u64) as usize);
                for (i, v) in b[..n].iter_mut().enumerate() {
                    *v = byte(self.0 - i as u64);
                }
                self.0 -= n as u64;
                Ok(n)
            }
        }
        impl Write for Pattern {
            fn write(&mut self, b: &[u8]) -> io::Result<usize> {
                assert!(self.0 >= b.len() as u64);
                for (i, v) in b.iter().enumerate() {
                    assert_eq!(*v, byte(self.0 - i as u64));
                }
                self.0 -= b.len() as u64;
                Ok(b.len())
            }
            fn flush(&mut self) -> io::Result<()> {
                Ok(())
            }
        }
        let pass = b"synthetic load test";
        let mut profile = vec![9; 16];
        profile.extend_from_slice(&*derive(pass, &profile)?);
        let path = std::env::temp_dir().join(format!("diary-load-{}", std::process::id()));
        let mut file = File::options()
            .read(true)
            .write(true)
            .create_new(true)
            .open(&path)?;
        std::fs::remove_file(path)?;
        for mib in [100u64, 500, 1024, 3072, 5120] {
            let size = mib * 1024 * 1024;
            let start = std::time::Instant::now();
            file.rewind()?;
            file.set_len(0)?;
            process(Pattern(size), &mut file, size, &profile, true, |_, _| true)?;
            file.sync_all()?;
            let encrypted = file.stream_position()?;
            let sealed = start.elapsed();
            file.rewind()?;
            let mut expected = Pattern(size);
            let mut last = 0;
            process(
                &mut file,
                &mut expected,
                encrypted,
                pass,
                false,
                |done, total| {
                    assert!(done >= last && done <= total && total == size);
                    last = done;
                    true
                },
            )?;
            assert_eq!((expected.0, last), (0, size));
            println!(
                "{mib} MiB seal {sealed:?} restore+compare {:?} bytes {encrypted}",
                start.elapsed() - sealed
            );
        }
        Ok(())
    }
}
