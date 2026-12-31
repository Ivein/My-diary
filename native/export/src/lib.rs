use base64::{engine::general_purpose::STANDARD, Engine};
use jni::{
    objects::{JByteArray, JObject, JString},
    sys::jbyteArray,
    JNIEnv,
};
use lopdf::{Document, Object, Writer};
use std::{
    fs::File,
    io::{self, Read, Write},
    os::fd::BorrowedFd,
    ptr,
};

type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;

// The catalogue and top-level page tree are emitted last. Only the xref and
// child page tree IDs survive between Android-rendered batches.
#[derive(Default)]
struct Pdf {
    offsets: Vec<u64>,
    roots: Vec<u32>,
    pages: usize,
    position: u64,
}

impl Pdf {
    fn append(&mut self, bytes: &[u8]) -> Result<Vec<u8>> {
        let mut doc = Document::load_mem(bytes)?;
        let mut out = Vec::new();
        if self.offsets.is_empty() {
            out.extend_from_slice(b"%PDF-1.7\n%\xE2\xE3\xCF\xD3\n");
            self.offsets.resize(3, 0);
        }
        doc.renumber_objects_with(self.offsets.len().try_into()?);
        let root = doc.catalog()?.get(b"Pages")?.as_reference()?;
        self.pages += doc.get_pages().len();
        doc.get_object_mut(root)?
            .as_dict_mut()?
            .set("Parent", Object::Reference((2, 0)));
        self.roots.push(root.0);
        for ((id, generation), obj) in doc.objects {
            if id as usize != self.offsets.len() || generation != 0 {
                return Err("Unexpected object sequence".into());
            }
            self.offsets.push(self.position + out.len() as u64);
            writeln!(out, "{id} 0 obj")?;
            Writer::write_object(&mut out, &obj)?;
            out.extend_from_slice(b"\nendobj\n");
        }
        self.position += out.len() as u64;
        Ok(out)
    }

    fn finish(&mut self) -> Result<Vec<u8>> {
        if self.pages == 0 {
            return Err("Empty PDF".into());
        }
        let mut out = Vec::new();
        self.offsets[1] = self.position;
        writeln!(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj")?;
        self.offsets[2] = self.position + out.len() as u64;
        write!(
            out,
            "2 0 obj\n<< /Type /Pages /Count {} /Kids [",
            self.pages
        )?;
        for id in &self.roots {
            write!(out, "{id} 0 R ")?;
        }
        writeln!(out, "] >>\nendobj")?;
        let xref = self.position + out.len() as u64;
        let size = self.offsets.len();
        writeln!(out, "xref\n0 {size}\n0000000000 65535 f ")?;
        for pos in &self.offsets[1..] {
            if *pos > 9_999_999_999 {
                return Err("PDF too large".into());
            }
            writeln!(out, "{pos:010} 00000 n ")?;
        }
        writeln!(
            out,
            "trailer\n<< /Size {size} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF"
        )?;
        Ok(out)
    }
}

fn is_english(env: &mut JNIEnv) -> Result<bool> {
    let locale = env
        .call_static_method(
            "java/util/Locale",
            "getDefault",
            "()Ljava/util/Locale;",
            &[],
        )?
        .l()?;
    let language = JString::from(
        env.call_method(locale, "getLanguage", "()Ljava/lang/String;", &[])?
            .l()?,
    );
    let value: String = env.get_string(&language)?.into();
    Ok(value == "en")
}

fn markdown(kind: &str, data: &[u8], english: bool) -> Result<Vec<u8>> {
    let media = match kind {
        "PHOTO" if english => Some("![Photo](data:image/jpeg;base64,"),
        "DRAWING" if english => Some("![Drawing](data:image/jpeg;base64,"),
        "AUDIO" if english => Some("[Audio](data:audio/mp4;base64,"),
        "PHOTO" => Some("![Фото](data:image/jpeg;base64,"),
        "DRAWING" => Some("![Рисунок](data:image/jpeg;base64,"),
        "AUDIO" => Some("[Аудиозапись](data:audio/mp4;base64,"),
        _ => None,
    };
    if let Some(prefix) = media {
        let mut out = format!("\n{prefix}");
        STANDARD.encode_string(data, &mut out);
        out.push_str(")\n\n");
        return Ok(out.into_bytes());
    }
    let text = std::str::from_utf8(data)?;
    let result = match kind {
        "TITLE" => format!(
            "\n## {}\n",
            if text.trim().is_empty() {
                (if english { "Entry" } else { "Запись" }).to_owned()
            } else {
                text.replace(['\r', '\n'], " ")
            }
        ),
        "META" | "TEXT" => format!("\n{text}\n\n"),
        "BODY" => format!("{text}\n"),
        "QUOTE" => format!("\n> {}\n\n", text.replace('\n', "\n> ")),
        "CHECKED" => format!("- [x] {text}\n"),
        "TASK" => format!("- [ ] {text}\n"),
        "DIVIDER" => "\n---\n\n".into(),
        "END" => "\n---\n".into(),
        _ => return Err("Unknown block".into()),
    };
    Ok(result.into_bytes())
}

fn fail(env: &mut JNIEnv) {
    if !env.exception_check().unwrap_or(true) {
        let english = is_english(env).unwrap_or(false);
        let _ = env.throw_new(
            "java/io/IOException",
            if english {
                "Export failed. Check free space and file permissions."
            } else {
                "Не удалось записать экспорт. Проверьте свободное место и доступ к файлу."
            },
        );
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_mydiary_data_export_NativeExport_start(
    mut env: JNIEnv,
    obj: JObject,
) {
    // Kotlin owns a private, zero-initialised long and closes it in use {}.
    if unsafe { env.set_rust_field(obj, "handle", Pdf::default()) }.is_err() {
        fail(&mut env);
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_mydiary_data_export_NativeExport_close(
    mut env: JNIEnv,
    obj: JObject,
) {
    if unsafe { env.take_rust_field::<_, _, Pdf>(obj, "handle") }.is_err() {
        fail(&mut env);
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_mydiary_data_export_NativeExport_encode(
    mut env: JNIEnv,
    obj: JObject,
    kind: JString,
    data: JByteArray,
) -> jbyteArray {
    let result = (|| -> Result<_> {
        let kind: String = env.get_string(&kind)?.into();
        let bytes = env.convert_byte_array(data)?;
        let output = match kind.as_str() {
            "PDF" | "TRAILER" => {
                let mut pdf = unsafe { env.get_rust_field::<_, _, Pdf>(&obj, "handle")? };
                if kind == "PDF" {
                    pdf.append(&bytes)?
                } else {
                    pdf.finish()?
                }
            }
            "TITLE" | "PHOTO" | "DRAWING" | "AUDIO" => {
                markdown(&kind, &bytes, is_english(&mut env)?)?
            }
            _ => markdown(&kind, &bytes, false)?,
        };
        Ok(env.byte_array_from_slice(&output)?.into_raw())
    })();
    result.unwrap_or_else(|_| {
        fail(&mut env);
        ptr::null_mut()
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_mydiary_data_export_NativeExport_copyBackup(
    mut env: JNIEnv,
    _obj: JObject,
    source: i32,
    target: i32,
    meter: JObject,
) {
    // ParcelFileDescriptor owns both descriptors through this synchronous call.
    let mut copy = || -> io::Result<()> {
        let mut input = File::from(unsafe { BorrowedFd::borrow_raw(source) }.try_clone_to_owned()?);
        let mut output =
            File::from(unsafe { BorrowedFd::borrow_raw(target) }.try_clone_to_owned()?);
        let total = input.metadata()?.len() as i64;
        let mut done = 0i64;
        let mut buf = vec![0u8; 256 * 1024];
        loop {
            if !env
                .call_method(&meter, "tick", "(JJ)Z", &[done.into(), total.into()])
                .and_then(|v| v.z())
                .unwrap_or(false)
            {
                return Err(io::ErrorKind::Interrupted.into());
            }
            let n = input.read(&mut buf)?;
            if n == 0 {
                break;
            }
            output.write_all(&buf[..n])?;
            done += n as i64;
        }
        if done != total {
            return Err(io::ErrorKind::UnexpectedEof.into());
        }
        output.flush()
    };
    if copy().is_err() {
        fail(&mut env);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use lopdf::dictionary;

    #[test]
    fn markdown_localizes_only_generated_text() {
        assert_eq!(markdown("TITLE", b"", true).unwrap(), b"\n## Entry\n");
        assert_eq!(
            markdown("TITLE", b"", false).unwrap(),
            "\n## Запись\n".as_bytes()
        );
        assert!(markdown("PHOTO", &[1], true)
            .unwrap()
            .starts_with(b"\n![Photo]"));
        assert_eq!(
            markdown("BODY", "Текст".as_bytes(), true).unwrap(),
            "Текст\n".as_bytes()
        );
    }

    #[test]
    fn independent_page_trees_share_one_catalogue() {
        let mut source = Document::with_version("1.4");
        let root = source.new_object_id();
        let page = source.add_object(dictionary! {
            "Type" => "Page", "Parent" => root,
            "MediaBox" => vec![0.into(), 0.into(), 595.into(), 842.into()]
        });
        source.objects.insert(
            root,
            dictionary! {
                "Type" => "Pages", "Kids" => vec![page.into()], "Count" => 1
            }
            .into(),
        );
        let catalog = source.add_object(dictionary! { "Type" => "Catalog", "Pages" => root });
        source.trailer.set("Root", catalog);
        let mut batch = Vec::new();
        source.save_to(&mut batch).unwrap();
        let mut pdf = Pdf::default();
        let mut output = Vec::new();
        for _ in 0..1300 {
            output.extend(pdf.append(&batch).unwrap());
        }
        output.extend(pdf.finish().unwrap());
        let joined = Document::load_mem(&output).unwrap();
        assert_eq!(joined.get_pages().len(), 1300);
    }
}
