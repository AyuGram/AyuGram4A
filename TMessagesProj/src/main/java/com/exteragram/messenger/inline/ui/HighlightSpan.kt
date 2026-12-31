/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.inline.ui

import android.text.TextPaint
import android.text.style.ClickableSpan
import android.view.View

import com.exteragram.messenger.inline.highlight.Highlight

class HighlightSpan(val highlight: Highlight, val source: String) {

    inner class Click : ClickableSpan() {
        val span: HighlightSpan get() = this@HighlightSpan

        override fun onClick(widget: View) = Unit

        override fun updateDrawState(ds: TextPaint) = Unit
    }

    val click = Click()

    var pressedColor = 0
        internal set

    var pressedSegment = 0
        internal set
}
