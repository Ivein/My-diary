package dev.mydiary.domain.model

private external fun rankTexts(fields: Array<String>, sentences: Int): IntArray?

data class Insights(val quotes: List<String>, val suggestions: List<String>, val related: List<LocalSample>)

private val boundary = Regex("""(?<=[.!?…])\s+|\n+""")

fun analyzePage(page: Entry, samples: List<LocalSample>): Insights {
    val sentences = (sequenceOf(page.body) + page.blocks.asSequence().filterNot { it.kind.media }.map { it.text })
        .flatMap { boundary.splitToSequence(it) }
        .map { it.trim() }.filter { it.isNotBlank() }
        .map { if (it.length > 480) it.take(479) + "…" else it }
        .distinct().take(64).toList().ifEmpty { listOfNotNull(page.title.take(160).takeIf(String::isNotBlank)) }
    if (sentences.isEmpty()) return Insights(emptyList(), emptyList(), emptyList())
    System.loadLibrary("diaryrecap")
    val texts = sentences + samples.map { it.title + " " + it.body }
    val scores = checkNotNull(rankTexts(texts.toTypedArray(), sentences.size))
    val neighbours = samples.indices.filter { scores[it + 3] >= 1200 }.sortedByDescending { scores[it + 3] }.take(5)
    val votes = mutableMapOf<String, Int>()
    for (i in neighbours) {
        for (tag in Tags.decode(samples[i].tags)) {
            if (tag !in page.tags) votes[tag] = votes.getOrDefault(tag, 0) + scores[i + 3]
        }
    }
    return Insights(scores.take(3).mapNotNull { sentences.getOrNull(it) },
        votes.keys.sortedByDescending { votes[it] }.take((Tags.MAX_COUNT - page.tags.size).coerceIn(0, 3)),
        neighbours.take(3).map { samples[it] })
}
