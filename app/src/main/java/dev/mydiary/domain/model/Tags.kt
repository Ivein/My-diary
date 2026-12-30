package dev.mydiary.domain.model

import java.text.Normalizer
import java.util.Locale

/** Commas separate tags; spaces inside a tag are allowed. Case never creates duplicate tags. */
object Tags {
    const val MAX_COUNT = 12
    const val MAX_LENGTH = 40
    fun normalize(tags: List<String>): List<String> = tags.map { value ->
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .filterNot { it.isISOControl() }.trim().trimStart('#').trim()
            .replace(Regex("\\s+"), " ").lowercase(Locale.ROOT).take(MAX_LENGTH).trim()
    }.filter { it.isNotBlank() }.distinct().take(MAX_COUNT)

    fun parse(input: String): List<String> = normalize(input.split(Regex("[,;\\n]|\\s+(?=#)")))
    fun encode(tags: List<String>): String = normalize(tags).joinToString("\n")
    fun decode(value: String): List<String> = if (value.isEmpty()) emptyList() else normalize(value.split('\n'))
}
