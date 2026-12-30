package dev.mydiary.data.importer

import dev.mydiary.tr

import dev.mydiary.domain.model.*
import java.time.*

private val spaces = Regex("""[\s\p{Zs}]+""")
// MyDiary renders list spans in PDF but exports plain lines or U+200B in TXT.
// Only consume prefixes, never digits in dates, decimal numbers or item text.
private val marker = Regex(
    """^[\t\p{Zs}\u200B]*(?:\([0-9]{1,3}\)|[0-9]{1,3}[.)](?![0-9])|[•●◦▪‣∙]|[-–—*](?=[\t\p{Zs}]))[\t\p{Zs}\u200B]*""",
    RegexOption.MULTILINE
)
internal fun startsListItem(text: String) = marker.matchAt(text, 0) != null

private fun String.comparisonText() = marker.replace(this, "").replace("\u200B", "")
    .replace(spaces, " ").trim().ifEmpty { trim() }

// Missing markers are normal, conflicting explicit numbering needs review.
private fun String.numbers() = marker.findAll(this).mapNotNull {
    it.value.filter(Char::isDigit).toIntOrNull()
}.toList()

internal fun Entry.compatibleNumbering(other: Entry): Boolean {
    if (body == other.body) return true
    val left = body.numbers()
    if (left.isEmpty()) return true
    val right = other.body.numbers()
    return right.isEmpty() || left == right
}

private fun preferredBody(pdf: String, txt: String): String =
    if (marker.findAll(pdf).count() > marker.findAll(txt).count()) pdf else txt

internal fun Entry.local(zone: ZoneId) = Instant.ofEpochMilli(createdAt).atZone(zone)
internal fun Entry.transferKey(zone: ZoneId) = Triple(local(zone).toLocalDate(),
    title.trim().replace(spaces, " "), body.comparisonText())

/** Match only one-to-one, without guessing from a similar title or diary prose. */
internal fun combineExports(pdf: ImportPreview, txt: ImportPreview, zone: ZoneId): ImportPreview {
    val text = txt.entries.groupBy { it.transferKey(zone) }
    val keys = pdf.entries.map { it.transferKey(zone) }
    val counts = keys.groupingBy { it }.eachCount()
    val review = mutableSetOf<String>()
    val sources = txt.entries.associate { it.id to "TXT" }.toMutableMap()
    val used = mutableSetOf<String>()
    val result = pdf.entries.mapIndexed { index, page ->
        val key = keys[index]
        val other = text[key]?.singleOrNull()
        sources[page.id] = "PDF"
        if (other == null || counts[key] != 1 || !page.compatibleNumbering(other)) {
            text[key]?.let { matches ->
                review += page.id
                matches.mapTo(review) { it.id }
            }
            page
        } else {
            sources[page.id] = "PDF + TXT"
            used += other.id
            page.copy(body = preferredBody(page.body, other.body), createdAt = other.createdAt, timeUnknown = other.timeUnknown)
        }
    } + txt.entries.filterNot { it.id in used }
    val remaining = result.size - used.size - review.size
    return pdf.copy(entries = result, sources = sources, reviewIds = review, warnings = buildList {
        add(tr("Совпало записей: ${used.size}. Время берём из TXT, фото, теги и настроение — из PDF. Сохраняем видимые маркеры списков.", "Matched entries: ${used.size}. Times come from TXT, photos, tags and moods from PDF. Visible list markers are preserved."))
        if (review.isNotEmpty()) add(tr("Несколько совпадений или разная нумерация: ${review.size}. Эти записи не выбраны. Отметьте нужные вручную.", "Multiple matches or conflicting numbering: ${review.size}. Select the entries you want manually."))
        if (remaining > 0) add(tr("Без однозначной пары: $remaining. Они будут добавлены отдельно. Проверьте возможные повторы.", "Unmatched: $remaining. These will be added separately. Check for duplicates."))
        addAll(pdf.warnings)
        addAll(txt.warnings)
    })
}

internal fun Entry.updatedTime(incoming: Entry, zone: ZoneId): Long =
    if (timeUnknown && !incoming.timeUnknown &&
        local(zone).toLocalDate() == incoming.local(zone).toLocalDate()) incoming.createdAt else createdAt
