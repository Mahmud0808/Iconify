package com.drdisagree.iconify

import android.view.LayoutInflater
import android.widget.TextClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.drdisagree.iconify.core.utils.clock.ClockCustomizer
import com.drdisagree.iconify.core.utils.clock.ClockElementEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.FutureTask

@RunWith(AndroidJUnit4::class)
class ClockCustomizerTest {

    @Test
    fun leadingZeroEditRoundTripsAloneAndWithOlderEdits() {
        val legacy = ClockCustomizer.parseEdits("""{"59":{"0":{"x":12}}}""")
        val position = legacy.getValue(59).getValue(0)
        assertEquals(ClockElementEdit(x = 12f), position)

        for (edit in listOf(ClockElementEdit(), position)) {
            val edits = mapOf(59 to mapOf(0 to edit.copy(hideLeadingZero = true)))
            assertEquals(edits, ClockCustomizer.parseEdits(ClockCustomizer.serializeEdits(edits)))
        }
    }

    @Test
    fun style59OnlyChangesTwelveHourTimeAndRestoresPaddingOnDisableOrReset() = onMainThread {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = LayoutInflater.from(context).inflate(R.layout.preview_lockscreen_clock_59, null)
        val (time, date) = ClockCustomizer.textViews(root).map { it as TextClock }
        val enabled = ClockElementEdit(hideLeadingZero = true)

        fun checkFormat(edit: ClockElementEdit?, expected: String) {
            val edits = if (edit == null) emptyMap() else mapOf(0 to edit)
            ClockCustomizer.applyEdits(root, edits, context, null)
            assertEquals(expected, time.format12Hour.toString())
            assertEquals("HH:mm", time.format24Hour.toString())
            assertEquals("EEEE, MMMM dd", date.format12Hour.toString())
            assertEquals("EEEE, dd MMMM", date.format24Hour.toString())
        }

        checkFormat(null, "hh:mm")
        checkFormat(enabled, "h:mm")
        checkFormat(enabled, "h:mm")
        checkFormat(enabled.copy(hideLeadingZero = false), "hh:mm")
        checkFormat(enabled, "h:mm")
        checkFormat(null, "hh:mm")
    }

    @Test
    fun style61ShowsCondensedTimeBelowDateOnNarrowDisplays() = onMainThread {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = LayoutInflater.from(context).inflate(R.layout.preview_lockscreen_clock_61, null)
        val (date, time) = ClockCustomizer.textViews(root).map { it as TextClock }

        assertEquals("text1", date.tag)
        assertEquals("accent1|nolineheight", time.tag)
        assertEquals(context.getColor(android.R.color.system_accent1_100), time.currentTextColor)
        assertEquals("hh:mm", time.format12Hour.toString())
        assertEquals("HH:mm", time.format24Hour.toString())
        assertTrue(time.textScaleX < 1f)

        val availableWidth = 280 * context.resources.displayMetrics.density
        for (sample in listOf("01:08", "11:11", "23:59")) {
            assertTrue("$sample exceeds 280dp", time.paint.measureText(sample) <= availableWidth)
        }
    }

    @Test
    fun leadingZeroIsRemovedFromEveryHourTokenOutsideQuotes() {
        assertEquals("h", ClockCustomizer.withoutLeadingZero("hh"))
        assertEquals("h:mm", ClockCustomizer.withoutLeadingZero("hh:mm"))
        assertEquals("h • mm a", ClockCustomizer.withoutLeadingZero("hh • mm a"))
        assertEquals("h : mm | MMM dd", ClockCustomizer.withoutLeadingZero("hh : mm | MMM dd"))
        assertEquals("'hh' h", ClockCustomizer.withoutLeadingZero("'hh' hh"))
        assertEquals(null, ClockCustomizer.withoutLeadingZero("h:mm a"))
        assertEquals(null, ClockCustomizer.withoutLeadingZero("HH:mm"))
        assertEquals(null, ClockCustomizer.withoutLeadingZero(null))
    }

    private fun onMainThread(block: () -> Unit) {
        val task = FutureTask { block() }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task)
        task.get()
    }
}
