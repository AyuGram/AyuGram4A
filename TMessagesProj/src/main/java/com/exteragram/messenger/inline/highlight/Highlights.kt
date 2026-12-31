/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.inline.highlight

import com.exteragram.messenger.inline.math.MathExpression
import com.exteragram.messenger.inline.math.MathOperators
import com.exteragram.messenger.inline.math.MathOptions
import com.exteragram.messenger.inline.math.MathResult
import com.exteragram.messenger.inline.math.MathUnit
import com.exteragram.messenger.inline.math.UnitKind
import com.exteragram.messenger.inline.rates.Currencies
import com.exteragram.messenger.inline.rates.CurrencyRates
import com.exteragram.messenger.inline.time.TimeZoneOptions
import com.exteragram.messenger.inline.time.TimeZones
import com.exteragram.messenger.inline.units.Measures

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Currency
import java.util.Locale

sealed class Highlight(val start: Int, val end: Int) {
    class Amount(start: Int, end: Int, val value: Double, val unit: MathUnit) : Highlight(start, end)
    class Time(start: Int, end: Int, val hour: Int, val minute: Int, val zone: ZoneId) : Highlight(start, end)
    class Range(start: Int, end: Int, val from: Highlight, val to: Highlight) : Highlight(start, end)

    val base: Highlight get() = if (this is Range) from else this
}

object Highlights {

    private const val MAX_HIGHLIGHTS = 60
    private const val MAX_CODE = 5
    private const val MAX_VALUE = 1e12
    private const val MAX_ZONE_WORDS = 3
    private const val ZONE_ABBREVIATION = 3
    private const val WHOLE_UNITS_FROM = 100.0
    private const val MAX_STAR_RATING = 5.0
    private const val MAX_DOLLAR_PREFIX = 2
    private const val MAX_RANGE_SIGN = 4
    private const val MAX_UPPERCASE_METRIC = 3
    private const val NO_MERIDIEM = ' '
    private const val DASHES = "-–—−"
    private const val VARIATION_SELECTOR = '\uFE0F'

    private val digitGroup = Regex("(?<=\\d)\u00A0(?=\\d{3}(?!\\d))")
    private val number = Regex("(?<![\\d.,])((?!0)\\d{1,3}(?:[ \\u00A0\\u202F.,]\\d{3})+(?!\\d)|\\d+)(?:[.,](\\d{1,8})(?!\\d))?")
    private val offset = Regex("(?iu)(?:utc|gmt|msk|мск) ?[+\\-−] ?\\d{1,2}(?::?\\d{2})?(?!\\d)")
    private val meridiem = Regex("(?i)[ap](?:m|\\.m\\.)(?![\\p{L}\\d])")
    private val shortMultipliers = mapOf("m" to 1e6, "mln" to 1e6, "b" to 1e9, "bn" to 1e9)
    private val wordCodes = setOf("ALL", "TOP", "CUP", "MAD", "SOS", "PEN", "BAM", "COP", "MOP")
    private val trailingOnlyCodes = setOf("AMD", "PHP", "TRY", "GEL")
    private val capitalOnlyCodes = setOf("GBP", "AMD", "KGS", Currencies.GRAM)
    private val skippedKinds = setOf(UnitKind.DURATION, UnitKind.DATA)
    private val looseZones = setOf("utc", "gmt", "msk", "мск")
    private val rangeWords = mapOf(
        "от" to "до", "с" to "до", "со" to "до", "від" to "до", "з" to "до", "між" to "і", "между" to "и",
        "from" to "to", "between" to "and"
    )
    private val dollarPrefixes = mapOf(
        "US" to "USD", "A" to "AUD", "AU" to "AUD", "C" to "CAD", "CA" to "CAD", "HK" to "HKD", "NZ" to "NZD",
        "S" to "SGD", "R" to "BRL", "MX" to "MXN", "NT" to "TWD"
    )

    fun find(text: CharSequence, options: MathOptions): List<Highlight> {
        var result: ArrayList<Highlight>? = null
        var now: ZonedDateTime? = null
        var consumed = 0
        for (match in number.findAll(text)) {
            if (match.range.first < consumed) {
                continue
            }
            val zones = options.timeZones
            if (zones != null && now == null) {
                now = zones.now ?: ZonedDateTime.now(zones.local)
            }
            val single = single(text, match, consumed, options, now)
            val highlight = range(text, match, single, options, now) ?: single ?: continue
            val highlights = result ?: ArrayList<Highlight>().also { result = it }
            highlights.add(highlight)
            consumed = highlight.end
            if (highlights.size >= MAX_HIGHLIGHTS) {
                break
            }
        }
        return result ?: emptyList()
    }

    private fun single(text: CharSequence, match: MatchResult, consumed: Int, options: MathOptions, now: ZonedDateTime?): Highlight? {
        val zones = options.timeZones
        if (zones != null && now != null) {
            time(text, match.range.first, zones, now)?.let { return it }
        }
        return amount(text, match, consumed, options)
    }

    private fun range(text: CharSequence, match: MatchResult, first: Highlight?, options: MathOptions, now: ZonedDateTime?): Highlight.Range? {
        if (first != null) {
            return unitRange(text, match, first, options, now)
        }
        val start = match.range.first
        var before = start - 1
        if (before >= 0) {
            if (text[before].isLetterOrDigit() || text[before] in ".,:/" || text[before] in DASHES) {
                return null
            }
            if (isSpace(text[before])) {
                before--
            }
            if (before >= 0 && (text[before] == '+' || text[before] == ')')) {
                return null
            }
        }
        val zones = options.timeZones
        if (zones != null && now != null) {
            timeRange(text, start, zones, now)?.let { return it }
        }
        val value = parse(match) ?: return null
        val numberEnd = match.range.last + 1
        val after = separatorEnd(text, numberEnd, start) ?: return null
        val next = number.matchAt(text, after) ?: return null
        val second = amount(text, next, after, options) ?: return null
        val raw = parse(next) ?: return null
        if (second.start != after || raw <= 0) {
            return null
        }
        val scaled = value * (second.value / raw)
        if (scaled <= 0 || scaled >= second.value) {
            return null
        }
        return Highlight.Range(start, second.end, Highlight.Amount(start, numberEnd, scaled, second.unit), second)
    }

    private fun unitRange(text: CharSequence, match: MatchResult, first: Highlight, options: MathOptions, now: ZonedDateTime?): Highlight.Range? {
        val after = separatorEnd(text, first.end, first.start) ?: return null
        var digit = after
        while (digit < text.length && digit - after < MAX_RANGE_SIGN && !text[digit].isDigit() && !text[digit].isLowerCase() &&
            text[digit] !in DASHES && text[digit] != '\n'
        ) {
            digit++
        }
        val next = number.matchAt(text, digit) ?: return null
        val second = single(text, next, after, options, now)
        if (second != null) {
            val same = when {
                first is Highlight.Amount && second is Highlight.Amount -> first.unit.code == second.unit.code && first.value < second.value
                first is Highlight.Time && second is Highlight.Time -> first.zone == second.zone
                else -> false
            }
            return if (same && second.start == after) Highlight.Range(first.start, second.end, first, second) else null
        }
        if (first !is Highlight.Amount || first.unit.kind != UnitKind.CURRENCY || first.start >= match.range.first || digit != after) {
            return null
        }
        val value = parse(next) ?: return null
        val end = next.range.last + 1
        if (value <= first.value || end < text.length && (text[end].isLetterOrDigit() || text[end] == '%')) {
            return null
        }
        if (end + 1 < text.length && text[end] in DASHES && text[end + 1].isDigit()) {
            return null
        }
        return Highlight.Range(first.start, end, first, Highlight.Amount(after, end, value, first.unit))
    }

    private fun timeRange(text: CharSequence, start: Int, options: TimeZoneOptions, now: ZonedDateTime): Highlight.Range? {
        val first = clock(text, start) ?: return null
        val after = separatorEnd(text, first.end, start) ?: return null
        val second = clock(text, after) ?: return null
        val to = time(text, after, options, now) ?: return null
        var meridiem = first.meridiem
        if (meridiem == NO_MERIDIEM) {
            if (second.meridiem == NO_MERIDIEM) {
                if (first.minute < 0) {
                    return null
                }
            } else {
                if (first.hour !in 1..12) {
                    return null
                }
                meridiem = if (first.hour % 12 <= second.hour % 12) second.meridiem else if (second.meridiem == 'p') 'a' else 'p'
            }
        }
        val from = Highlight.Time(start, first.end, hour24(first.hour, meridiem), first.minute.coerceAtLeast(0), to.zone)
        return Highlight.Range(start, to.end, from, to)
    }

    private fun separatorEnd(text: CharSequence, from: Int, start: Int): Int? {
        dashEnd(text, from)?.let { return it }
        if (start < 2 || !isSpace(text[start - 1]) || from >= text.length || !isSpace(text[from])) {
            return null
        }
        var openerStart = start - 1
        while (openerStart > 0 && text[openerStart - 1].isLetter()) {
            openerStart--
        }
        if (openerStart == start - 1 || openerStart > 0 && text[openerStart - 1].isDigit()) {
            return null
        }
        val closing = rangeWords[text.substring(openerStart, start - 1).lowercase(Locale.ROOT)] ?: return null
        val wordStart = from + 1
        val end = wordEnd(text, wordStart)
        if (!text.substring(wordStart, end).equals(closing, ignoreCase = true) || end + 1 >= text.length || !isSpace(text[end])) {
            return null
        }
        return end + 1
    }

    private fun dashEnd(text: CharSequence, from: Int): Int? {
        var index = from
        if (index < text.length && isSpace(text[index])) {
            index++
        }
        if (index >= text.length || text[index] !in DASHES) {
            return null
        }
        index++
        if (index < text.length && isSpace(text[index])) {
            index++
        }
        return if (index < text.length) index else null
    }

    fun convert(highlight: Highlight, options: MathOptions, locale: Locale, twelveHour: Boolean, format: Locale? = null): String? = when (highlight) {
        is Highlight.Range -> {
            val from = convert(highlight.from, options, locale, twelveHour, format)
            val start = highlight.from
            val end = highlight.to
            val to = if (start is Highlight.Time && end is Highlight.Time && end.hour * 60 + end.minute < start.hour * 60 + start.minute) {
                time(end, options, twelveHour, 1)
            } else {
                convert(end, options, locale, twelveHour, format)
            }
            if (from == null || to == null) null else join(highlight, from, to)
        }
        is Highlight.Time -> time(highlight, options, twelveHour, 0)
        is Highlight.Amount -> if (highlight.unit.kind == UnitKind.CURRENCY) {
            money(highlight, options, format ?: locale)
        } else {
            measure(highlight, options, locale, format)
        }
    }

    private fun time(time: Highlight.Time, options: MathOptions, twelveHour: Boolean, dayOffset: Long): String? {
        val zones = options.timeZones ?: return null
        return TimeZones.convert(time.hour, time.minute, time.zone, zones.local, zones.now ?: ZonedDateTime.now(zones.local), twelveHour, dayOffset)
    }

    private fun join(range: Highlight.Range, from: String, to: String): String {
        if (range.from is Highlight.Amount) {
            val suffix = to.takeLastWhile { !it.isDigit() }
            if (suffix.isNotEmpty() && from.endsWith(suffix)) {
                return from.dropLast(suffix.length) + "–" + to
            }
            val prefix = from.takeWhile { !it.isDigit() }
            if (prefix.isNotEmpty() && to.startsWith(prefix)) {
                return from + "–" + to.substring(prefix.length)
            }
        }
        return "$from – $to"
    }

    private fun money(amount: Highlight.Amount, options: MathOptions, locale: Locale): String? {
        val rates = options.rates ?: return null
        val target = options.localCurrency ?: Currencies.FALLBACK
        val value = amount.value * (rates.rate(amount.unit.code, target) ?: return null)
        val currency = try {
            Currency.getInstance(target)
        } catch (e: IllegalArgumentException) {
            null
        }
        val sign = Currencies.sign(target)
        if (currency == null || sign == null && currency.getSymbol(locale) == target) {
            val shown = if (currency != null && value >= WHOLE_UNITS_FROM) Math.round(value).toDouble() else value
            val text = MathExpression.format(MathResult(shown, false, options.decimalSeparator, Currencies.unit(target), grouping = options.grouping))
            return text?.replace(digitGroup, DecimalFormatSymbols.getInstance(locale).groupingSeparator.toString())
        }
        val format = NumberFormat.getCurrencyInstance(locale)
        format.currency = currency
        format.isGroupingUsed = options.grouping
        format.minimumFractionDigits = 0
        format.maximumFractionDigits = if (value >= WHOLE_UNITS_FROM) 0 else currency.defaultFractionDigits.coerceAtLeast(0)
        if (format is DecimalFormat && sign != null && currency.getSymbol(locale) == target) {
            format.decimalFormatSymbols = format.decimalFormatSymbols.apply { currencySymbol = sign }
        }
        return format.format(value)
    }

    private fun measure(amount: Highlight.Amount, options: MathOptions, locale: Locale, format: Locale?): String? {
        val target = Measures.implicitTarget(amount.unit, amount.value, options.imperial) ?: return null
        val russian = locale.language == "ru" || locale.language == "be"
        val value = target.fromBase(amount.unit.toBase(amount.value))
        val text = MathExpression.format(MathResult(value, true, options.decimalSeparator, target, russian, grouping = options.grouping))
        if (format == null) {
            return text
        }
        return text?.replace(digitGroup, DecimalFormatSymbols.getInstance(format).groupingSeparator.toString())
    }

    private class Clock(val hour: Int, val minute: Int, val meridiem: Char, val end: Int)

    private fun hour24(hour: Int, meridiem: Char): Int =
        if (meridiem == NO_MERIDIEM) hour else hour % 12 + if (meridiem == 'p') 12 else 0

    private fun clock(text: CharSequence, from: Int): Clock? {
        if (from > 0 && (text[from - 1].isLetter() || text[from - 1] == ':')) {
            return null
        }
        var index = from
        while (index < text.length && text[index].isDigit()) {
            index++
        }
        if (index == from || index - from > 2) {
            return null
        }
        val hour = text.substring(from, index).toInt()
        var minute = -1
        if (index + 2 < text.length && (text[index] == ':' || text[index] == '.') && text[index + 1].isDigit() && text[index + 2].isDigit()) {
            val after = index + 3
            if (after < text.length && (text[after].isDigit() || text[after] in ".,:" && after + 1 < text.length && text[after + 1].isDigit())) {
                return null
            }
            minute = (text[index + 1] - '0') * 10 + (text[index + 2] - '0')
            index = after
        }
        var meridiem = NO_MERIDIEM
        val marker = this.meridiem.matchAt(text, if (index < text.length && isSpace(text[index])) index + 1 else index)
        if (marker != null) {
            if (hour !in 1..12) {
                return null
            }
            meridiem = marker.value[0].lowercaseChar()
            index = marker.range.last + 1
        } else if (hour > 23) {
            return null
        }
        if (minute > 59) {
            return null
        }
        return Clock(hour, minute, meridiem, index)
    }

    private fun time(text: CharSequence, from: Int, options: TimeZoneOptions, now: ZonedDateTime): Highlight.Time? {
        val clock = clock(text, from) ?: return null
        if (clock.meridiem == NO_MERIDIEM && clock.minute < 0) {
            return null
        }
        val hour = hour24(clock.hour, clock.meridiem)
        val minute = clock.minute.coerceAtLeast(0)
        val (zone, end) = zoneAt(text, clock.end, options, clock.meridiem != NO_MERIDIEM) ?: return null
        if (TimeZones.convert(hour, minute, zone, options.local, now, false) == null) {
            return null
        }
        return Highlight.Time(from, end, hour, minute, zone)
    }

    private fun zoneAt(text: CharSequence, from: Int, options: TimeZoneOptions, meridiem: Boolean): Pair<ZoneId, Int>? {
        var index = from
        if (index < text.length && isSpace(text[index])) {
            index++
        }
        val open = index < text.length && text[index] == '('
        if (open) {
            index++
        }
        var zone: ZoneId? = null
        var end = -1
        val offsetMatch = offset.matchAt(text, index)
        if (offsetMatch != null) {
            zone = TimeZones.zoneOf(offsetMatch.value, null)
            end = offsetMatch.range.last + 1
            if (zoneAt(text, end, options, false) != null) {
                zone = TimeZones.zoneOf(text.substring(index, index + ZONE_ABBREVIATION), null)
                end = index + ZONE_ABBREVIATION
            }
        } else {
            val words = words(text, index, MAX_ZONE_WORDS + 1)
            if (words.isEmpty()) {
                return null
            }
            val first = text.substring(index, words[0])
            if (first.equals("по", ignoreCase = true)) {
                for (count in minOf(MAX_ZONE_WORDS, words.size - 1) downTo 1) {
                    zone = TimeZones.zoneOf(text.substring(words[0] + 1, words[count]), options.places) ?: continue
                    end = words[count]
                    break
                }
            } else {
                for (count in minOf(MAX_ZONE_WORDS, words.size - 1) downTo 1) {
                    if (!text.substring(words[count - 1] + 1, words[count]).equals("time", ignoreCase = true)) {
                        continue
                    }
                    zone = TimeZones.zoneOf(text.substring(index, words[count - 1]), options.places) ?: continue
                    end = words[count]
                    break
                }
                if (zone == null && (first.all { it.isUpperCase() } ||
                            first.length == ZONE_ABBREVIATION && (meridiem || first.lowercase(Locale.ROOT) in looseZones))
                ) {
                    zone = TimeZones.zoneOf(first, null)
                    end = words[0]
                }
            }
        }
        if (zone == null || end < text.length && text[end].isLetterOrDigit()) {
            return null
        }
        if (open) {
            if (end >= text.length || text[end] != ')') {
                return null
            }
            end++
        }
        return zone to end
    }

    private fun words(text: CharSequence, from: Int, max: Int): List<Int> {
        val ends = ArrayList<Int>(max)
        var index = from
        while (ends.size < max && index < text.length && text[index].isLetter()) {
            while (index < text.length && (text[index].isLetter() || text[index] == '-' && index + 1 < text.length && text[index + 1].isLetter())) {
                index++
            }
            ends.add(index)
            if (index + 1 < text.length && isSpace(text[index]) && text[index + 1].isLetter()) {
                index++
            } else {
                break
            }
        }
        return ends
    }

    private fun amount(text: CharSequence, match: MatchResult, consumed: Int, options: MathOptions): Highlight.Amount? {
        var value = parse(match) ?: return null
        var end = match.range.last + 1
        var cursor = end
        val glued = cursor < text.length && text[cursor].isLetter()
        val wordStart = when {
            glued -> cursor
            cursor + 1 < text.length && isSpace(text[cursor]) && text[cursor + 1].isLetter() -> cursor + 1
            else -> -1
        }
        if (wordStart >= 0) {
            val wordEnd = wordEnd(text, wordStart)
            val word = text.substring(wordStart, wordEnd).lowercase(Locale.ROOT)
            val multiplier = MathOperators.multipliers[word]?.takeIf { glued || word !in MathOperators.gluedMultipliers }
                ?: shortMultipliers[word]?.takeIf { glued }
            if (multiplier != null) {
                value *= multiplier
                end = wordEnd
                cursor = if (wordEnd < text.length && text[wordEnd] == '.') wordEnd + 1 else wordEnd
            }
        }
        if (value >= MAX_VALUE) {
            return null
        }
        val rates = options.rates
        if (rates != null) {
            price(text, match.range.first, end, cursor, value, consumed, rates, options.localCurrency ?: Currencies.FALLBACK)?.let { return it }
        }
        return if (options.units) measure(text, match.range.first, cursor, value, options.imperial) else null
    }

    private fun price(
        text: CharSequence,
        numberStart: Int,
        numberEnd: Int,
        cursor: Int,
        value: Double,
        consumed: Int,
        rates: CurrencyRates,
        target: String
    ): Highlight.Amount? {
        if (value <= 0) {
            return null
        }
        var start = numberStart
        var end = numberEnd
        var code: String? = null
        var tokenStart = cursor
        if (tokenStart < text.length && isSpace(text[tokenStart])) {
            tokenStart++
        }
        if (tokenStart < text.length) {
            val c = text[tokenStart]
            if (c.isLetter()) {
                val tokenEnd = wordEnd(text, tokenStart)
                val word = text.substring(tokenStart, tokenEnd)
                code = wordCode(word, false, rates)
                if (code != null) {
                    end = tokenEnd
                } else if (tokenEnd + 1 < text.length && isSpace(text[tokenEnd]) && text[tokenEnd + 1].isLetter()) {
                    val secondEnd = wordEnd(text, tokenEnd + 1)
                    code = Currencies.qualified(word, text.substring(tokenEnd + 1, secondEnd), rates)?.code
                    if (code != null) {
                        end = secondEnd
                    }
                }
            } else if (tokenStart + 1 == text.length || !text[tokenStart + 1].isDigit()) {
                code = signCode(c, rates)
                if (code != null) {
                    end = tokenStart + 1
                    if (end < text.length && text[end] == VARIATION_SELECTOR) {
                        end++
                    }
                }
            }
        }

        var leadingCode: String? = null
        var leadingStart = numberStart - 1
        if (leadingStart >= consumed && isSpace(text[leadingStart])) {
            leadingStart--
        }
        if (leadingStart > consumed && text[leadingStart] == VARIATION_SELECTOR) {
            leadingStart--
        }
        if (leadingStart >= consumed) {
            val c = text[leadingStart]
            if (c in 'A'..'Z') {
                val codeEnd = leadingStart + 1
                while (leadingStart > consumed && text[leadingStart - 1] in 'A'..'Z' && codeEnd - leadingStart < MAX_CODE) {
                    leadingStart--
                }
                if (leadingStart == 0 || !text[leadingStart - 1].isLetter()) {
                    leadingCode = wordCode(text.substring(leadingStart, codeEnd), true, rates)
                }
            } else if (c == '$') {
                var prefixStart = leadingStart
                while (prefixStart > consumed && text[prefixStart - 1].isLetter() && leadingStart - prefixStart <= MAX_DOLLAR_PREFIX) {
                    prefixStart--
                }
                if (prefixStart == leadingStart) {
                    leadingCode = signCode(c, rates)
                } else {
                    val prefixed = dollarPrefixes[text.substring(prefixStart, leadingStart)]
                    if (prefixed != null && rates.supports(prefixed) && (prefixStart == 0 || !text[prefixStart - 1].isLetter())) {
                        leadingCode = prefixed
                        leadingStart = prefixStart
                    }
                }
            } else {
                leadingCode = signCode(c, rates)
            }
        }
        if (leadingCode != null && (code == null && !(end < text.length && text[end].isLetterOrDigit()) || code == leadingCode)) {
            code = leadingCode
            start = leadingStart
        } else if (numberStart > 0 && text[numberStart - 1].isLetter()) {
            return null
        }
        if (code == null || code == target) {
            return null
        }
        if (code == Currencies.STARS && (value <= MAX_STAR_RATING || value % 1.0 != 0.0)) {
            return null
        }
        return Highlight.Amount(start, end, value, Currencies.unit(code))
    }

    private fun measure(text: CharSequence, numberStart: Int, cursor: Int, value: Double, imperial: Boolean): Highlight.Amount? {
        if (numberStart > 0 && text[numberStart - 1].isLetter()) {
            return null
        }
        var index = cursor
        if (index < text.length && isSpace(text[index])) {
            index++
        }
        if (index >= text.length) {
            return null
        }
        var unit: MathUnit? = null
        var end: Int
        val c = text[index]
        if (c == '°') {
            end = index + 1
            if (end < text.length && isSpace(text[end])) {
                end++
            }
            if (end < text.length) {
                unit = Measures.temperature(text[end])
                end++
            }
        } else if (c.isLetter()) {
            val wordEnd = unitWordEnd(text, index)
            val word = text.substring(index, wordEnd)
            end = wordEnd
            if (wordEnd + 1 < text.length && (text[wordEnd] == '/' || text[wordEnd] == ' ') && text[wordEnd + 1].isLetter()) {
                val secondEnd = unitWordEnd(text, wordEnd + 1)
                unit = Measures.compound(word, text[wordEnd], text.substring(wordEnd + 1, secondEnd))
                if (unit != null) {
                    end = secondEnd
                }
            }
            if (unit == null && wordEnd < text.length && text[wordEnd] == '²') {
                unit = Measures.word("$word²")
                end = wordEnd + 1
            }
            if (unit == null && word.length > 1 && !Currencies.isWord(word)) {
                unit = Measures.word(word)
                end = wordEnd
                if (unit != null && word.length <= MAX_UPPERCASE_METRIC && word.all { it in 'A'..'Z' } && Measures.isImperial(unit) == false) {
                    unit = null
                }
            }
        } else {
            unit = Measures.symbol(c)
            end = index + 1
        }
        if (unit == null || unit.kind in skippedKinds || end < text.length && text[end].isLetterOrDigit()) {
            return null
        }
        var start = numberStart
        var amount = value
        if (unit.kind == UnitKind.TEMPERATURE) {
            if (numberStart > 0 && (text[numberStart - 1] == '-' || text[numberStart - 1] == '−') &&
                (numberStart == 1 || !text[numberStart - 2].isLetterOrDigit())
            ) {
                start--
                amount = -value
            }
        } else if (value <= 0) {
            return null
        }
        val system = Measures.isImperial(unit)
        if (system == null || system == imperial) {
            return null
        }
        val target = Measures.implicitTarget(unit, amount, imperial) ?: return null
        if (Measures.isImperial(target) != imperial) {
            return null
        }
        return Highlight.Amount(start, end, amount, unit)
    }

    private fun parse(match: MatchResult): Double? {
        val literal = StringBuilder()
        for (c in match.groupValues[1]) {
            if (c.isDigit()) {
                literal.append(c)
            }
        }
        val fraction = match.groupValues[2]
        if (fraction.isNotEmpty()) {
            literal.append('.').append(fraction)
        }
        return literal.toString().toDoubleOrNull()
    }

    private fun signCode(c: Char, rates: CurrencyRates): String? = Currencies.symbol(c, rates)?.code

    private fun wordCode(word: String, leading: Boolean, rates: CurrencyRates): String? {
        val code = Currencies.word(word, rates)?.code ?: return null
        if (word.all { it in 'A'..'Z' }) {
            if (word in wordCodes || leading && word in trailingOnlyCodes) {
                return null
            }
        } else if (leading || code in capitalOnlyCodes) {
            return null
        }
        return code
    }

    private fun wordEnd(text: CharSequence, from: Int): Int {
        var index = from
        while (index < text.length && text[index].isLetter()) {
            index++
        }
        return index
    }

    private fun unitWordEnd(text: CharSequence, from: Int): Int {
        var index = from
        while (index < text.length && text[index].isLetterOrDigit()) {
            index++
        }
        return index
    }

    private fun isSpace(c: Char): Boolean = c == ' ' || c == ' ' || c == ' '
}
