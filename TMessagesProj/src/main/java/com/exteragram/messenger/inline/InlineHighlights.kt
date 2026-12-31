/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.inline

import android.text.Spannable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.CharacterStyle
import android.text.style.ClickableSpan

import com.exteragram.messenger.inline.highlight.Highlight
import com.exteragram.messenger.inline.highlight.Highlights
import com.exteragram.messenger.inline.math.MathOptions
import com.exteragram.messenger.inline.math.UnitKind
import com.exteragram.messenger.inline.rates.Currencies
import com.exteragram.messenger.inline.ui.HighlightSpan
import com.exteragram.messenger.inlineHighlights
import com.exteragram.messenger.inlineResults
import com.exteragram.messenger.inlineTimeZones

import org.telegram.messenger.LocaleController
import org.telegram.messenger.RichMessageLayout
import org.telegram.ui.Components.AnimatedEmojiSpan
import org.telegram.ui.Components.TextStyleSpan
import org.telegram.ui.Components.URLSpanMono
import org.telegram.utils.code.highlight.CodeHighlighting


object InlineHighlights {

    private const val RICH_CONFLICTS = RichMessageLayout.TEXT_FLAG_MONO or RichMessageLayout.TEXT_FLAG_URL or RichMessageLayout.TEXT_FLAG_WEBPAGE_URL

    private val richConflictBlocks = setOf(RichMessageLayout.TEXT_FLAG_BLOCK_CODE, RichMessageLayout.TEXT_FLAG_BLOCK_BUTTON)

    @JvmField
    var onRatesUpdated: Runnable? = null

    private val rates = InlineRates {
        val callback = onRatesUpdated
        onRatesUpdated = null
        callback?.run()
    }

    @JvmStatic
    fun insert(cs: CharSequence): CharSequence {
        if (TextUtils.isEmpty(cs)) {
            return cs
        }
        val existing = if (cs is Spannable) cs.getSpans(0, cs.length, HighlightSpan::class.java) else null
        if (!inlineResults || !inlineHighlights || cs.none { it.isDigit() }) {
            if (cs is Spannable && !existing.isNullOrEmpty()) {
                for (span in existing) {
                    cs.removeSpan(span.click)
                    cs.removeSpan(span)
                }
            }
            return cs
        }
        if (inlineTimeZones) {
            InlineZonePlaces.prepare()
        }
        var spannable: Spannable? = null
        var reused: HashSet<HighlightSpan>? = null
        for (highlight in Highlights.find(cs, options())) {
            val start = highlight.start
            val end = highlight.end
            if (cs is Spanned && hasConflictingSpan(cs, start, end)) {
                continue
            }
            val source = cs.subSequence(start, end).toString()
            if (cs is Spannable && !existing.isNullOrEmpty()) {
                val match = existing.firstOrNull { span ->
                    (reused == null || span !in reused) &&
                        cs.getSpanStart(span) == start &&
                        cs.getSpanEnd(span) == end &&
                        cs.getSpanStart(span.click) == start &&
                        cs.getSpanEnd(span.click) == end &&
                        span.source == source &&
                        sameHighlight(span.highlight, highlight)
                }
                if (match != null) {
                    (reused ?: HashSet<HighlightSpan>(existing.size).also { reused = it }).add(match)
                    continue
                }
            }
            val target = spannable ?: (cs as? Spannable ?: SpannableString(cs)).also { spannable = it }
            val span = HighlightSpan(highlight, source)
            target.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            target.setSpan(span.click, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (cs is Spannable && !existing.isNullOrEmpty()) {
            val kept = reused
            for (span in existing) {
                if (kept == null || span !in kept) {
                    cs.removeSpan(span.click)
                    cs.removeSpan(span)
                }
            }
        }
        return spannable ?: cs
    }

    fun convert(highlight: Highlight): String? {
        return Highlights.convert(highlight, options(), InlineResults.appLocale(), !LocaleController.is24HourFormat, InlineResults.formatLocale())
    }

    fun needsRates(highlight: Highlight): Boolean {
        val base = highlight.base
        return base is Highlight.Amount && base.unit.kind == UnitKind.CURRENCY
    }

    fun requestRates(highlight: Highlight) {
        val base = highlight.base
        if (base is Highlight.Amount && base.unit.kind == UnitKind.CURRENCY) {
            rates.rate(base.unit.code, rates.localCurrency() ?: Currencies.FALLBACK)
        }
    }


    private fun options(): MathOptions = InlineResults.options(rates, InlineResults.decimalSeparator())

    private fun sameHighlight(a: Highlight, b: Highlight): Boolean {
        if (a.start != b.start || a.end != b.end) {
            return false
        }
        return when {
            a is Highlight.Amount && b is Highlight.Amount ->
                a.value == b.value &&
                    a.unit.code == b.unit.code &&
                    a.unit.kind == b.unit.kind &&
                    a.unit.scale == b.unit.scale &&
                    a.unit.offset == b.unit.offset
            a is Highlight.Time && b is Highlight.Time ->
                a.hour == b.hour && a.minute == b.minute && a.zone == b.zone
            a is Highlight.Range && b is Highlight.Range ->
                sameHighlight(a.from, b.from) && sameHighlight(a.to, b.to)
            else -> false
        }
    }

    private fun hasConflictingSpan(spanned: Spanned, start: Int, end: Int): Boolean {
        for (span in spanned.getSpans(start, end, CharacterStyle::class.java)) {
            val spanStart = spanned.getSpanStart(span)
            val spanEnd = spanned.getSpanEnd(span)
            if (spanStart >= end || spanEnd <= start) {
                continue
            }
            if (span is HighlightSpan.Click) {
                continue
            }
            if (span is ClickableSpan || span is URLSpanMono || span is CodeHighlighting.Span || span is AnimatedEmojiSpan) {
                return true
            }
            if (span is TextStyleSpan && (span.isMono || span.isSpoiler)) {
                return true
            }
            if (span is RichMessageLayout.StyleSpan &&
                ((span.flags and RICH_CONFLICTS) != 0 || (span.flags and RichMessageLayout.TEXT_FLAG_BLOCKS) in richConflictBlocks)
            ) {
                return true
            }
        }
        return false
    }
}
