package com.cse489.smartlandmarks.domain

import com.cse489.smartlandmarks.ui.add.LandmarkFormValidator
import com.cse489.smartlandmarks.ui.list.LandmarkListViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.util.Locale

class DomainLogicTest {

    private fun landmark(id: Int, title: String, score: Double?) =
        Landmark(id, title, 23.0, 90.0, null, score, 0, null)

    private val sample = listOf(
        landmark(1, "Bravo", 10.0),
        landmark(2, "alpha", 30.0),
        landmark(3, "Charlie", 20.0),
        landmark(4, "Delta", 10.0),
    )

    @Test
    fun `sorts by score both ways with title as tie-breaker`() {
        assertEquals(listOf(2, 3, 1, 4), applySortAndFilter(sample, SortOrder.SCORE_HIGH_TO_LOW, null).map { it.id })
        assertEquals(listOf(1, 4, 3, 2), applySortAndFilter(sample, SortOrder.SCORE_LOW_TO_HIGH, null).map { it.id })
    }

    @Test
    fun `landmarks without a score come last and never pass a score filter`() {
        val withUnknown = sample + landmark(9, "Unknown", null)
        assertEquals(9, applySortAndFilter(withUnknown, SortOrder.SCORE_HIGH_TO_LOW, null).last().id)
        assertEquals(9, applySortAndFilter(withUnknown, SortOrder.SCORE_LOW_TO_HIGH, null).last().id)
        assertTrue(applySortAndFilter(withUnknown, SortOrder.SCORE_HIGH_TO_LOW, 0.0).none { it.id == 9 })
        assertEquals("Visits: —", Formatters.visitSummary(null, null, Locale.US))
    }

    @Test
    fun `minimum score filter is inclusive`() {
        assertEquals(listOf(2, 3), applySortAndFilter(sample, SortOrder.SCORE_HIGH_TO_LOW, 20.0).map { it.id })
        assertTrue(applySortAndFilter(sample, SortOrder.SCORE_HIGH_TO_LOW, 31.0).isEmpty())
    }

    @Test
    fun `colour follows the rank of the real scores, red low to green high`() {
        val range = ScoreRange.from(listOf(10.0, 30.0, 20.0, 30.0))
        assertEquals(listOf(10.0, 20.0, 30.0), range.steps)
        assertEquals(0.0, range.fraction(10.0), 1e-9)
        assertEquals(0.5, range.fraction(20.0), 1e-9)
        assertEquals(1.0, range.fraction(30.0), 1e-9)
        fun rgb(argb: Int) = Triple(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
        val (lowR, lowG, lowB) = rgb(ScoreColors.argbFor(0.0))
        assertTrue("low score is red", lowR > 200 && lowG < 60 && lowB < 60)
        val (highR, highG, highB) = rgb(ScoreColors.argbFor(1.0))
        assertTrue("high score is green", highG > 200 && highR < 60 && highB < 60)
        val (midR, midG, midB) = rgb(ScoreColors.argbFor(0.5))
        assertTrue("middle score is amber/yellow", midR > 150 && midG > 150 && midB < 60)
        assertEquals(0xFF, ScoreColors.argbFor(0.3) ushr 24) // opaque
    }

    @Test
    fun `an extreme outlier does not squash the other colours`() {
        // Real values seen on the faculty server on 3 Dec 2026 (a far-away visit scores hugely negative).
        val range = ScoreRange.from(listOf(-27268.2, 0.0, 0.0, 7.98, 15.98))
        assertEquals(0.0, range.fraction(-27268.2), 1e-9)
        assertEquals(1.0 / 3, range.fraction(0.0), 1e-9)
        assertEquals(2.0 / 3, range.fraction(7.98), 1e-9)
        assertEquals(1.0, range.fraction(15.98), 1e-9)
    }

    @Test
    fun `score range handles equal, unknown and empty data`() {
        assertEquals(0.5, ScoreRange.from(listOf(0.0, 0.0)).fraction(0.0), 0.0) // all equal: neutral
        assertEquals(0.25, ScoreRange.from(listOf(-5.0, 5.0, 10.0)).fraction(0.0), 1e-9) // between two scores
        assertTrue(ScoreRange.from(emptyList()).isEmpty)
        assertEquals(0.0, ScoreRange.EMPTY.fraction(Double.NaN), 0.0)
    }

    @Test
    fun `the minimum-score filter steps through the real distinct scores`() {
        val items = listOf(landmark(1, "a", 0.0), landmark(2, "b", 7.98), landmark(3, "c", 0.0), landmark(4, "d", null))
        assertEquals(listOf(0.0, 7.98), LandmarkListViewModel.scoreSteps(items))
        assertTrue(LandmarkListViewModel.scoreSteps(emptyList()).isEmpty())
    }

    @Test
    fun `a score that rounds to zero is shown as 0, never -0`() {
        assertEquals("0", Formatters.score(-0.0, Locale.US))
        assertEquals("0", Formatters.score(-0.004, Locale.US))
        assertEquals("0", Formatters.score(0.004, Locale.US))
        assertEquals("0", Formatters.score(-0.0, Locale.GERMANY))
        // Real negatives keep their sign.
        assertEquals("-0.01", Formatters.score(-0.006, Locale.US))
        assertEquals("-1,551,514.4", Formatters.score(-1551514.395609125, Locale.US))
    }

    @Test
    fun `formats scores, distances and times`() {
        assertEquals("27.8", Formatters.score(27.8, Locale.US))
        assertEquals("0", Formatters.score(0.0, Locale.US))
        assertEquals("123.45 m", Formatters.distance(123.45, Locale.US))
        assertEquals("1,168.92 m", Formatters.distance(1168.92, Locale.US))
        assertEquals("—", Formatters.distance(null, Locale.US))
        assertEquals("23.750000", Formatters.coordinate(23.75))
        assertEquals("No visits yet", Formatters.visitSummary(0, 0.0, Locale.US))
        assertEquals("1 visit · avg 812.35 m", Formatters.visitSummary(1, 812.35, Locale.US))
        assertEquals("4 visits · avg 3,250 m", Formatters.visitSummary(4, 3250.0, Locale.US))
        assertEquals("1 Jan 2026, 6:00 AM", Formatters.dateTime(1767225600000, ZoneId.of("Asia/Dhaka"), Locale.US))
    }

    @Test
    fun `image paths are resolved against the server base url`() {
        val base = "https://labs.anontech.info/cse489/exm3/"
        assertEquals("https://labs.anontech.info/cse489/exm3/uploads/a.jpg", resolveImageUrl(base, "uploads/a.jpg"))
        assertEquals("https://labs.anontech.info/cse489/exm3/uploads/a.jpg", resolveImageUrl(base, "/uploads/a.jpg"))
        assertEquals("https://cdn.example/x.png", resolveImageUrl(base, "https://cdn.example/x.png"))
        assertNull(resolveImageUrl(base, "  "))
        assertNull(resolveImageUrl(base, null))
    }

    @Test
    fun `add form validation`() {
        val (valid, errors) = LandmarkFormValidator.validate(" Lalbagh Fort ", "23.7189", "90,3882", hasImage = true)
        assertNotNull(valid)
        assertEquals("Lalbagh Fort", valid!!.title)
        assertEquals(90.3882, valid.lon, 1e-9)
        assertTrue(errors.isEmpty)

        val (invalid, problems) = LandmarkFormValidator.validate("", "95", "abc", hasImage = false)
        assertNull(invalid)
        assertNotNull(problems.title)
        assertEquals("Must be between -90 and 90", problems.lat)
        assertEquals("Not a number", problems.lon)
        assertNotNull(problems.image)
    }
}
