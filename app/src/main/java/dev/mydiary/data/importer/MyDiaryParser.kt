package dev.mydiary.data.importer

import dev.mydiary.tr

import dev.mydiary.domain.model.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream

/** Never splits an entry at a blank paragraph. A recognized full date line is the boundary. */
class MyDiaryParser {
    companion object {
        val MAX_BYTES get() = (Runtime.getRuntime().maxMemory() / 3).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val BKP_MESSAGE = tr("Формат .bkp не поддерживается напрямую. Пожалуйста, используйте экспорт в текст/HTML в My Diary и импортируйте текстовый файл", "Direct .bkp import is unavailable. Export your entries as text in My Diary, then select the TXT file here.")
    }
    private val clock = Regex("""\d{1,2}:\d{2}""")
    private val datePatterns = listOf(
        "d.M.uuuu H:mm:ss", "d.M.uuuu H:mm", "d.M.uuuu", "d/M/uuuu H:mm", "d/M/uuuu",
        "uuuu/MM/dd H:mm:ss", "uuuu/MM/dd H:mm", "uuuu/MM/dd", "uuuu-MM-dd HH:mm:ss", "uuuu-MM-dd HH:mm", "uuuu-MM-dd", "d MMMM uuuu H:mm", "d MMMM uuuu",
        "MMMM d, uuuu H:mm", "MMMM d, uuuu"
    )
    internal fun date(text: String, zone: ZoneId): Long? {
        var clean = text.trim().removePrefix("Дата:").removePrefix("Date:").trim()
        clean = clean.removePrefix("[").removeSuffix("]").trim().replace(Regex("\\s+"), " ")
        runCatching { return Instant.parse(clean).toEpochMilli() }
        for (locale in listOf(Locale.forLanguageTag("ru"), Locale.ENGLISH)) {
            for (pattern in datePatterns) {
                val f = DateTimeFormatter.ofPattern(pattern, locale).withResolverStyle(ResolverStyle.STRICT)
                runCatching { return LocalDateTime.parse(clean, f).atZone(zone).toInstant().toEpochMilli() }
                runCatching { return LocalDate.parse(clean, f).atStartOfDay(zone).toInstant().toEpochMilli() }
            }
        }
        return null
    }
    fun parse(bytes: ByteArray, name: String, fallbackTime: Long, zone: ZoneId = ZoneId.systemDefault()): ImportPreview {
        require(bytes.isNotEmpty()) { tr("Выберите непустой файл", "Choose a nonempty file") }
        if (name.endsWith(".bkp", true)) {
            if (bytes.size < 4 || bytes[0] != 80.toByte() || bytes[1] != 75.toByte()) error(BKP_MESSAGE)
            val results = mutableListOf<Entry>()
            val warnings = mutableListOf<String>()
            var total = 0
            ZipInputStream(bytes.inputStream()).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(++count <= 1000) { BKP_MESSAGE }
                    // Bound every decompressed entry, including unrecognized binary payloads.
                    val payload = zip.readBytesBounded(MAX_BYTES - total)
                    total += payload.size
                    if (!entry.isDirectory && entry.name.endsWith(".txt", true)) {
                        val result = parse(payload, "export.txt", fallbackTime, zone)
                        results += result.entries; warnings += result.warnings
                    }
                    zip.closeEntry()
                }
            }
            require(results.isNotEmpty()) { BKP_MESSAGE }
            return ImportPreview(results.distinctBy { it.id }, warnings.distinct())
        }
        return parseText(bytes.inputStream(), fallbackTime, zone)
    }

    fun parseText(input: java.io.InputStream, fallbackTime: Long, zone: ZoneId = ZoneId.systemDefault(),
        progress: (ImportProgress) -> Unit = {}): ImportPreview {
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        val lines = ArrayList<String>()
        val warnings = mutableListOf<String>()
        fun make(title: String, body: String, time: Long, headerLine: String = "", identityTime: Long = time): Entry {
            val normalizedTitle = title.trim().ifEmpty { body.lineSequence().firstOrNull { it.isNotBlank() }?.take(80) ?: tr("Импортированная запись", "Imported entry") }
            // Deterministic IDs make a second import of the same records idempotent.
            val hasTime = clock.containsMatchIn(headerLine)
            val identity = if (hasTime || headerLine.isEmpty()) identityTime.toString() else "date-$identityTime"
            val id = UUID.nameUUIDFromBytes("kreosoft\u0000$identity\u0000$normalizedTitle\u0000$body".toByteArray()).toString()
            return Entry(id, normalizedTitle, body.trim(), time, timeUnknown = !hasTime)
        }
        // MyDiary TXT uses a date, a blank line, a title and a body. Only a
        // divider followed by another header (or EOF) ends a record.
        val divider = "-".repeat(45)
        val header = Regex("[0-9]{4}/[0-9]{2}/[0-9]{2}(?: [0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?)?")
        val records = mutableListOf<Entry>()
        var standard = false
        var dividerAt = -1
        var chars = 0L
        fun finish(end: Int) {
            val time = date(lines.first(), zone)
                ?: error(tr("Некорректная дата MyDiary в записи ${records.size + 1}", "Invalid date in MyDiary entry ${records.size + 1}"))
            val titleAt = if (lines.getOrNull(1)?.isBlank() == true) 2 else 1
            require(titleAt < end) { tr("Пустая запись MyDiary №${records.size + 1}", "Empty MyDiary entry ${records.size + 1}") }
            val body = lines.subList(titleAt + 1, end).joinToString("\n").trim()
            records += make(lines[titleAt], body, time, lines.first())
            lines.clear()
            chars = 0
        }
        progress(ImportProgress(tr("Чтение TXT", "Reading TXT")))
        try {
            var lineNumber = 0
            java.io.InputStreamReader(input, decoder).buffered().forEachLine { raw ->
                val line = if (++lineNumber == 1) raw.removePrefix("\uFEFF") else raw
                if (lines.isEmpty() && line.isBlank()) return@forEachLine
                if (lineNumber % 128 == 0) progress(ImportProgress(tr("Чтение TXT · строк", "Reading TXT · lines"), lineNumber))
                require('\u0000' !in line) { tr("Выберите текстовый экспорт TXT.", "Choose a TXT export.") }
                if (lines.isEmpty()) {
                    require(!line.trimStart().startsWith("<")) { tr("Это HTML-файл. Выберите текстовый экспорт TXT.", "This is HTML. Choose a TXT export.") }
                    standard = header.matches(line.trim())
                }
                if (standard && dividerAt >= 0 && line.isNotBlank()) {
                    if (header.matches(line.trim())) finish(dividerAt)
                    dividerAt = -1
                }
                if (standard && line.trim() == divider) dividerAt = lines.size
                chars += line.length + 12
                require(chars <= Runtime.getRuntime().maxMemory() / 6) { tr("Слишком много текста в одном блоке TXT.", "Too much text in one TXT section.") }
                lines.add(line)
            }
        } catch (_: java.nio.charset.CharacterCodingException) {
            error(tr("Сохраните TXT в кодировке UTF-8.", "Save the TXT file in UTF-8."))
        }
        require(lines.isNotEmpty()) { tr("В файле не найдено записей", "No entries found") }
        if (records.isNotEmpty() || dividerAt >= 0) {
            finish(if (dividerAt >= 0) dividerAt else lines.size)
            return ImportPreview(records.distinctBy { it.id }, warnings)
        }
        val markers = lines.mapIndexedNotNull { index, line -> date(line, zone)?.let { index to it } }
        if (markers.isEmpty()) {

            warnings += tr("Даты не распознаны: весь файл будет одной записью с текущей датой. Проверьте предпросмотр.", "No dates detected. The entire file will become one entry dated today. Check the preview.")
            val first = lines.indexOfFirst { it.isNotBlank() }
            return ImportPreview(listOf(make(lines[first], lines.drop(first + 1).joinToString("\n"), fallbackTime, identityTime = 0L)), warnings)
        }
        val firstMarker = markers.first().first
        val prefix = lines.take(firstMarker).filter { it.isNotBlank() && !it.trim().matches(Regex("[-=_]{3,}")) }
        // Supported layouts: Title / Date / Body, or Date / Title / Body.
        val titleBeforeDate = prefix.isNotEmpty()
        if (prefix.size > 1) warnings += tr("Перед первой датой несколько строк. Проверьте заголовок первой записи.", "Several lines precede the first date. Check the first title.")
        val entries = markers.mapIndexed { markerIndex, (index, time) ->
            val end = markers.getOrNull(markerIndex + 1)?.first ?: lines.size
            val section = lines.subList(index + 1, end).toMutableList()
            if (titleBeforeDate && markerIndex + 1 < markers.size) {
                while (section.isNotEmpty() && section.last().isBlank()) section.removeAt(section.lastIndex)
                if (section.isNotEmpty()) section.removeAt(section.lastIndex)
            }
            while (section.isNotEmpty() && section.first().isBlank()) section.removeAt(0)
            val title = if (titleBeforeDate) {
                if (markerIndex == 0) prefix.last() else {
                    val previousStart = markers[markerIndex - 1].first + 1
                    lines.subList(previousStart, index).lastOrNull { it.isNotBlank() }.orEmpty()
                }
            } else if (section.isNotEmpty()) section.removeAt(0) else tr("Импортированная запись", "Imported entry")
            make(title, section.joinToString("\n"), time, lines[index])
        }
        require(entries.size <= 50_000) { tr("Слишком много записей в одном файле", "Too many entries in one file") }
        return ImportPreview(entries.distinctBy { it.id }, warnings)
    }
}

fun java.io.InputStream.readBytesBounded(maxBytes: Int): ByteArray {
    require(maxBytes >= 0) { tr("Файл слишком большой", "File too large") }
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        total += n
        require(total <= maxBytes) { tr("Недостаточно памяти. Разделите экспорт на части.", "Low memory. Split the export into smaller files.") }
        output.write(buffer, 0, n)
    }
    return output.toByteArray()
}
