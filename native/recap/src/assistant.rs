use super::*;
use std::collections::BTreeMap;

type Vector = BTreeMap<String, f64>;

fn terms(text: &str) -> Vector {
    let mut v = Vector::new();
    for word in text.split(|c: char| !c.is_alphabetic()) {
        let term = word
            .chars()
            .take(6)
            .flat_map(char::to_lowercase)
            .collect::<String>();
        if term.chars().count() >= 3
            && !matches!(
                term.as_str(),
                "как"
                    | "что"
                    | "это"
                    | "так"
                    | "для"
                    | "мне"
                    | "меня"
                    | "мой"
                    | "моя"
                    | "был"
                    | "была"
                    | "было"
                    | "были"
                    | "очень"
                    | "сегодн"
                    | "потом"
                    | "уже"
                    | "ещё"
                    | "всё"
                    | "the"
                    | "and"
                    | "was"
                    | "for"
                    | "with"
                    | "that"
                    | "this"
                    | "have"
            )
        {
            *v.entry(term).or_default() += 1.;
        }
    }
    v
}

fn cosine(a: &Vector, b: &Vector) -> f64 {
    let (a, b) = if a.len() <= b.len() { (a, b) } else { (b, a) };
    a.iter().filter_map(|(k, x)| b.get(k).map(|y| x * y)).sum()
}

// Normalized log TF-IDF. Each sentence is a node in the TextRank graph.
fn rank(mut docs: Vec<Vector>, n: usize) -> Vec<i32> {
    let mut query = Vector::new();
    let mut df = Vector::new();
    for (i, d) in docs.iter().enumerate() {
        for (k, v) in d {
            *df.entry(k.clone()).or_default() += 1.;
            if i < n {
                *query.entry(k.clone()).or_default() += v;
            }
        }
    }
    let count = docs.len() as f64;
    for d in docs.iter_mut().chain([&mut query]) {
        let mut norm = 0.;
        for (k, v) in d.iter_mut() {
            *v = (1. + v.ln()) * (1. + ((count + 1.) / (df[k] + 1.)).ln());
            norm += *v * *v;
        }
        let scale = norm.sqrt().max(1.);
        for v in d.values_mut() {
            *v /= scale;
        }
    }
    let mut graph = vec![vec![0.; n]; n];
    for i in 0..n {
        for j in 0..i {
            graph[i][j] = cosine(&docs[i], &docs[j]);
            graph[j][i] = graph[i][j];
        }
    }
    for row in &mut graph {
        let sum: f64 = row.iter().sum();
        if sum > 0. {
            for w in row {
                *w /= sum;
            }
        }
    }
    let mut scores = vec![1.; n];
    for _ in 0..12 {
        let mut next = vec![0.15; n];
        for (row, score) in graph.iter().zip(scores) {
            for (dest, w) in next.iter_mut().zip(row) {
                *dest += 0.85 * score * w;
            }
        }
        scores = next;
    }
    let mut best: Vec<_> = (0..n).collect();
    best.sort_by(|&a, &b| scores[b].total_cmp(&scores[a]));
    best.truncate(3);
    best.sort_unstable();
    let mut out: Vec<i32> = best.into_iter().map(|i| i as i32).collect();
    out.resize(3, -1);
    out.extend(
        docs[n..]
            .iter()
            .map(|d| (cosine(d, &query) * 10000.).round() as i32),
    );
    out
}

#[no_mangle]
pub extern "system" fn Java_dev_mydiary_domain_model_LocalInsightsKt_rankTexts(
    mut env: JNIEnv,
    _class: JObject,
    fields: JObjectArray,
    n: i32,
) -> jintArray {
    let mut run = || -> Option<jintArray> {
        let size = env.get_array_length(&fields).ok()?;
        if !(1..=64).contains(&n) || !(0..=365).contains(&(size - n)) {
            return None;
        }
        let mut docs = Vec::new();
        for i in 0..size {
            let field = JString::from(env.get_object_array_element(&fields, i).ok()?);
            let field = env.auto_local(field);
            let text: String = env.get_string(&field).ok()?.into();
            docs.push(terms(&text));
        }
        let data = rank(docs, n as usize);
        let result = env.new_int_array(data.len() as i32).ok()?;
        env.set_int_array_region(&result, 0, &data).ok()?;
        Some(result.into_raw())
    };
    run().unwrap_or(ptr::null_mut())
}

#[test]
fn ranks() {
    assert_eq!(rank(vec![terms("..."), terms("лес")], 1), [0, -1, -1, 0]);
    let docs = [
        "чай",
        "горный маршрут",
        "новый маршрут",
        "горный склон",
        "маршрут горный",
        "ужин",
    ];
    let result = rank(docs.map(terms).to_vec(), 4);
    assert_eq!(&result[..3], &[1, 2, 3]);
    assert!(result[3] > 5000 && result[4] == 0);
}
