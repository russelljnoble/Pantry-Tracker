package app.pantrytracker

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DateReaderTest {
    private val today = LocalDate.of(2026, 12, 31)
    private fun read(vararg rows: String) = readExpiryDate(rows.toList(), today)
    private fun check(expected: String?, vararg rows: String) =
        assertEquals(rows.joinToString(" | "), expected, read(*rows)?.let { LocalDate.ofEpochDay(it.day).toString() })

    @Test fun `common ways of printing a date`() {
        for (text in listOf(
            "14 JAN 27", "BB 14 JAN 27", "14JAN27", "14JAN2027", "BEST BEFORE 14/01/27", "14.01.2027", "14-01-27", "14 01 27",
            "14th January 2027", "2027-01-14", "2027 JAN 14", "January 14, 2027", "USE BY: 14/1/27", "EXP 140127", "BBE14JAN27",
            "BB 14 JAN 27 L2 13:45", "14/01/27 13:45", "14 Jan '27",
        )) check("2027-01-14", text)
    }

    @Test fun `day comes before month`() {
        check("2027-04-03", "03/04/27")
        assertNull(read("03/04/27")!!.doubt)
        check("2027-01-14", "01/14/27") // Only possible the American way round.
        assertNotNull(read("01/14/27")!!.doubt)
        check("2027-01-14", "27/01/14") // Only possible with the year first.
        assertNotNull(read("27/01/14")!!.doubt)
    }

    @Test fun `missing parts are filled in and pointed out`() {
        check("2027-01-31", "JAN 2027")
        check("2028-02-29", "BB FEB 28")
        check("2027-06-30", "06/2027")
        check("2027-01-14", "14 JAN")
        check("2027-01-14", "14 JAN 13:45")
        check("2026-12-28", "28 DEC") // Just expired, rather than good for another year.
        for (text in listOf("JAN 2027", "06/2027", "14 JAN")) assertNotNull(text, read(text)!!.doubt)
    }

    @Test fun `labels pick the right date`() {
        check("2027-01-14", "PKD 01/12/26 BB 14/01/27")
        check("2027-01-14", "BB 14/01/27 PKD 01/12/26")
        check("2027-01-14", "PACKED ON 20/12/26", "BEST BEFORE", "14/01/27")
        check(null, "PACKED ON 20/12/26")
        check("2027-01-14", "20/12/26", "14/01/27")
        assertNotNull(read("20/12/26", "14/01/27")!!.doubt)
        assertNull(read("PKD 01/12/26 BB 14/01/27")!!.doubt)
    }

    @Test fun `misread letters and digits`() {
        check("2027-01-14", "I4/O1/27")
        check("2027-10-05", "O5 0CT 27")
        check("2027-09-14", "14 5EP 27")
        check("2027-08-14", "14 AU6 27")
    }

    @Test fun `other numbers are not dates`() {
        for (text in listOf(
            "9300601768226", "L2 13:45:12", "NET 500 g", "1800 025 010", "Energy 10.5 12 20", "31/02/27", "14/01/55", "140127",
            "MARGARINE 30", "14 JAN 2019", "31 FEB", "ABN 12 345 678 901", "BEST BEFORE SEE LID", "DECAF 20 PODS", "",
        )) check(null, text)
    }

    @Test fun `neighbouring text is read as one row`() {
        val pieces = listOf(
            TextPiece("14 JAN 27", 200, 102, 122), TextPiece("BEST BEFORE", 10, 100, 120), TextPiece("L2 13:45", 10, 140, 160),
        )
        assertEquals(listOf("BEST BEFORE 14 JAN 27", "L2 13:45"), textRows(pieces))
    }

    @Test fun `several pictures must agree`() {
        val vote = DateVote()
        val right = DateReading(10, "a")
        val wrong = DateReading(20, "b")
        assertFalse(vote.add(right)); assertFalse(vote.add(right)); assertFalse(vote.add(wrong))
        assertFalse(vote.add(right)); assertFalse(vote.add(null)); assertFalse(vote.add(right))
        assertTrue(vote.add(right))
        vote.clear()
        assertFalse(vote.add(right))
    }
}
