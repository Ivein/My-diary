mod assistant;
use jni::{
    objects::{JIntArray, JObject, JObjectArray, JString},
    sys::jintArray,
    JNIEnv,
};
use std::ptr;

// A word contains letters or numbers. Apostrophes and hyphens can join its parts.
fn words(text: &str) -> usize {
    let (mut count, mut inside, mut connector) = (0, false, false);
    for c in text.chars() {
        if c.is_alphanumeric() {
            if !inside {
                count += 1;
            }
            inside = true;
            connector = false;
        } else if inside && !connector && matches!(c, '-' | '‐' | '‑' | '’' | '\'') {
            connector = true;
        } else if !matches!(c, '\u{300}'..='\u{36f}') {
            inside = false;
            connector = false;
        }
    }
    count
}

// Day and month indices are local, zero based. Input rows end with a variable-length list of tag IDs.
// Output: words, happiest month bitset, 12 mood triples, 366 daily frequencies, tag frequencies.
const DAYS: usize = 2 + 12 * 3;
const TAGS: usize = DAYS + 366;
fn aggregate(mut rows: &[i32], tags: usize) -> Option<Vec<i32>> {
    if tags > rows.len() {
        return None;
    }
    let mut out = vec![0; TAGS + tags];
    while !rows.is_empty() {
        let [day @ 0..=365, month @ 0..=11, mood @ 0..=2, n @ 0..=12, rest @ ..] = rows else {
            return None;
        };
        out[DAYS + *day as usize] += 1;
        out[2 + *month as usize * 3 + *mood as usize] += 1;
        for &id in rest.get(..*n as usize)? {
            if id < 0 || id as usize >= tags {
                return None;
            }
            out[TAGS + id as usize] += 1;
        }
        rows = &rest[*n as usize..];
    }
    let (mut best, mut base) = (0i64, 1i64);
    for month in 0..12 {
        let i = 2 + month * 3;
        let happy = i64::from(out[i]);
        if happy == 0 {
            continue;
        }
        let total = i64::from(out[i] + out[i + 1] + out[i + 2]);
        if happy * base > best * total {
            out[1] = 0;
            best = happy;
            base = total;
        }
        if happy * base == best * total {
            out[1] |= 1 << month;
        }
    }
    Some(out)
}

#[no_mangle]
pub extern "system" fn Java_dev_mydiary_domain_model_YearReviewKt_summarizeYear(
    mut env: JNIEnv,
    _class: JObject,
    meta: JIntArray,
    fields: JObjectArray,
    tags: i32,
) -> jintArray {
    let run = || -> Option<jintArray> {
        let mut rows = vec![0; env.get_array_length(&meta).ok()? as usize];
        env.get_int_array_region(&meta, 0, &mut rows).ok()?;
        let mut data = aggregate(&rows, tags.try_into().ok()?)?;
        // Never concatenate the diary or retain a reference to an entry across iterations.
        for i in 0..env.get_array_length(&fields).ok()? {
            let field = JString::from(env.get_object_array_element(&fields, i).ok()?);
            let field = env.auto_local(field);
            let text: String = env.get_string(&field).ok()?.into();
            data[0] = data[0].saturating_add(words(&text) as i32);
        }
        let result = env.new_int_array(data.len() as i32).ok()?;
        env.set_int_array_region(&result, 0, &data).ok()?;
        Some(result.into_raw())
    };
    let mut run = run;
    run().unwrap_or(ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn multilingual() {
        assert_eq!(words("Кое-что о дне… 123! 👋 It's cafe\u{301}."), 6);
        assert_eq!(words("… — 🧡 !!!"), 0);
        assert_eq!(words("Радость—грусть и юго-запад"), 4);
    }
    #[test]
    fn tied_ratios_and_leap_day() {
        let a = aggregate(
            &[59, 1, 0, 1, 0, 59, 1, 2, 0, 365, 11, 0, 1, 0, 364, 11, 1, 0],
            1,
        )
        .unwrap();
        assert_eq!(a[1], 2 | 2048);
        assert_eq!(a[DAYS + 59], 2);
        assert_eq!(a[DAYS + 365], 1);
        assert_eq!(a[TAGS], 2);
        assert_eq!(&a[5..8], &[1, 0, 1]);
    }
    #[test]
    fn share_beats_count() {
        let a = aggregate(&[0, 0, 0, 0, 1, 0, 0, 0, 2, 0, 1, 0, 31, 1, 0, 0], 0).unwrap();
        assert_eq!(a[1], 2);
        assert_eq!(aggregate(&[0, 0, 1, 0], 0).unwrap()[1], 0);
    }
    #[test]
    fn invalid_rows() {
        for row in [
            &[1, 2, 1][..],
            &[366, 1, 0, 0],
            &[1, 2, 0, 1, 9],
            &[0, 0, 0, 2, 0],
        ] {
            assert!(aggregate(row, 1).is_none());
        }
    }
}
