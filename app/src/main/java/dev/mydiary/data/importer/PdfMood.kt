package dev.mydiary.data.importer

import dev.mydiary.domain.model.Mood

/** Recognise the face drawn by MyDiary, independent of the PDF's raster resolution.
 * Only called for the square badge at the top right of a dated page. */
internal fun pdfMood(pixels: IntArray, width: Int, height: Int): Mood? {
    if (width < 16 || height < 16 || pixels.size != width * height) return null
    var pink = 0
    var topHeart = 0
    var leftHeart = 0
    var rightHeart = 0
    var warm = 0
    var leftEye = 0
    var rightEye = 0
    var leftTear = 0
    var rightTear = 0
    var red = 0
    var mouth = 0
    var left = 100
    var right = 0
    var top = 100
    var bottom = 0
    val sums = IntArray(100)
    val counts = IntArray(100)
    // A fixed-size grid keeps thresholds comparable across export quality settings.
    for (y in 10..89) for (x in 10..89) {
        val c = pixels[(y * height / 100) * width + x * width / 100]
        if (c ushr 24 < 128) continue
        val r = c ushr 16 and 255
        val g = c ushr 8 and 255
        val b = c and 255
        // MyDiary draws a pale pink face with three saturated hearts around its edge.
        if (r > 190 && g > 125 && b > g + 8 && r > b + 20) pink++
        if (r > 190 && g < 125 && b in (g + 8)..175) {
            if (x >= 60 && y <= 25) topHeart++
            if (x <= 25 && y in 40..70) leftHeart++
            if (x >= 70 && y >= 70) rightHeart++
        }
        if (r > 170 && r > b + 50) {
            warm++
            if (g < 125) red++
        }
        if (y > 45 && b > 155 && b > r + 50) {
            if (x < 45) leftTear++ else if (x > 55) rightTear++
        }
        if (maxOf(r,g,b) > 100) continue
        if (y in 24..52) {
            if (x in 14..44) leftEye++
            if (x in 56..86) rightEye++
        }
        if (y in 55..86 && x in 25..75) {
            mouth++
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
            sums[x] += y
            counts[x]++
        }
    }
    if (pink > 2500 && minOf(topHeart, leftHeart, rightHeart) > 30 &&
        minOf(leftEye, rightEye) >= 12 && mouth >= 25) return Mood.AFFECTION
    if (warm < 1800 || minOf(leftEye, rightEye) < 12) return null
    if (minOf(leftTear, rightTear) >= 35) return Mood.CRYING
    if (maxOf(leftTear, rightTear) >= 35) return Mood.TEARFUL
    if (red > warm / 2) return Mood.ANGRY
    if (minOf(leftEye, rightEye) > 350) return Mood.COOL
    if (mouth < 25 || right - left < 12) return null
    if (mouth > 360 && bottom - top > 12) return Mood.LAUGH
    if (bottom - top <= 5) return Mood.NEUTRAL
    fun mean(range: IntRange): Float {
        val n = range.sumOf { counts[it] }
        return if (n == 0) Float.NaN else range.sumOf { sums[it] }.toFloat() / n
    }
    val edge = (right - left) / 5
    val curve = mean(46..54) - (mean(left..left + edge) + mean(right - edge..right)) / 2
    return when {
        curve > 2f -> Mood.SMILE
        curve < -2f -> Mood.SAD
        else -> null
    }
}
