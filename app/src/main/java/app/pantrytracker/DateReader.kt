package app.pantrytracker

import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth

/** An expiry date found in printed text. [doubt] says why it needs a closer look, if it does. */
data class DateReading(val day: Long, val source: String, val doubt: String? = null)

/** A piece of text and where it is in the picture. */
data class TextPiece(val text: String, val left: Int, val top: Int, val bottom: Int)

/** Joins pieces that sit side by side, so that a label and the date next to it are read together. */
fun textRows(pieces: List<TextPiece>): List<String> {
    val rows = mutableListOf<MutableList<TextPiece>>()
    for (piece in pieces.sortedBy { it.top + it.bottom }) {
        val last = rows.lastOrNull()?.last()
        val sameRow = last != null &&
            (piece.top + piece.bottom) - (last.top + last.bottom) < minOf(piece.bottom - piece.top, last.bottom - last.top)
        if (sameRow) rows.last() += piece else rows += mutableListOf(piece)
    }
    return rows.map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } }
}

private val months = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

/** Letters that printed digits are often mistaken for, and the reverse for months. */
private val toDigit = mapOf('O' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'L' to '1', '|' to '1', 'Z' to '2', 'S' to '5', 'B' to '8')
private val toLetter = mapOf('0' to 'O', '1' to 'I', '5' to 'S', '6' to 'G', '8' to 'B')

private val numberLike = Regex("""(?<![A-Z0-9])[0-9OQDIL|ZSB]*[0-9][0-9OQDIL|ZSB]*(?![A-Z0-9])""")
private val monthLike = Regex("""(?<![A-Z])[A-Z0-9]{3}(?![0-9])""")

private fun tidy(row: String): String {
    val upper = row.uppercase()
    val withMonths = monthLike.replace(upper) { match ->
        val letters = match.value.map { toLetter[it] ?: it }.joinToString("")
        if (match.value.any { it.isLetter() } && letters in months) letters else match.value
    }
    return numberLike.replace(withMonths) { match -> match.value.map { toDigit[it] ?: it }.joinToString("") }
}

private const val SEP = """[ ./\\,'-]{0,3}"""
private const val GAP = """ ?[ ./\\,-] ?"""
private const val YEAR = """(20\d\d|\d\d)(?!\d)"""
private const val START = """(?<![\d.])"""
private const val DAY = """(\d{1,2})(?:ST|ND|RD|TH)?"""
/** A short or full month name, and not the start of another word such as MARGARINE. */
private val NAME = "(${months.joinToString("|")})(?:R?UARY|CH|IL|E|Y|UST|T|TEMBER|OBER|EMBER)?(?![A-Z])"
private val MONTH = "(?<![A-Z])$NAME"

private val dayMonthYear = Regex("$START$DAY$SEP$NAME$SEP$YEAR")
private val monthDayYear = Regex("$MONTH$SEP$DAY$GAP$YEAR")
private val yearMonthDay = Regex("$START(20\\d\\d)$SEP$NAME$SEP(\\d{1,2})(?!\\d)")
private val yearFirst = Regex("$START(20\\d\\d)$GAP(\\d{1,2})$GAP(\\d{1,2})(?!\\d)")
private val numbers = Regex("$START(\\d{1,2})$GAP(\\d{1,2})$GAP$YEAR")
private val monthYearNumbers = Regex("$START(\\d{1,2}) ?[/.-] ?(20\\d\\d)(?!\\d)")
private val monthYear = Regex("$MONTH$SEP$YEAR")
private val dayMonth = Regex("$START$DAY$SEP$NAME(?!$SEP\\d+(?![\\d:]))") // A time may follow, but not a year.
private val runTogether = Regex("$START(\\d\\d)(\\d\\d)(20\\d\\d|\\d\\d)(?!\\d)")

private val expiryLabel = Regex("""BEST ?BEFORE|BEST ?BY|USE ?BY|(?<![A-Z])(BBE?|B\.B\.?|B/B|BEST|EXP[A-Z]*|UB|U/B)(?![A-Z])""")
private val otherLabel = Regex("""PACKED|PACK(ED|ING)? ?(ON|DATE)|BAKED|MADE|(?<![A-Z])(PKD|PKG|P/D|MFG|MFD|MAN|PROD[A-Z]*|MANUF[A-Z]*)(?![A-Z])""")

private const val CHECK_ORDER = "Check the day and month are the right way round."
private const val NO_DAY = "Only a month was printed, so this is its last day."
private const val NO_YEAR = "No year was printed, so check it."
private const val SEVERAL = "More than one date was printed, so check this is the right one."

/** Finds the expiry date in rows of printed text, reading 03/04/27 as 3 April. */
fun readExpiryDate(rows: List<String>, today: LocalDate): DateReading? {
    val text = rows.joinToString("\n", transform = ::tidy)
    val taken = mutableListOf<IntRange>()
    val found = mutableListOf<Pair<DateReading, Boolean?>>() // With whether it is labelled as an expiry date.

    fun year(printed: String) = if (printed.length == 2) 2000 + printed.toInt() else printed.toInt()
    fun date(year: Int, month: Int, day: Int): LocalDate? = try {
        // Anything further away than this is a misreading, or not a date at all.
        LocalDate.of(year, month, day).takeIf { it > today.minusYears(2) && it < today.plusYears(10) }
    } catch (_: DateTimeException) {
        null
    }
    fun lastDay(year: Int, month: Int) =
        if (month !in 1..12) null else date(year, month, YearMonth.of(year, month).lengthOfMonth())
    fun month(name: String) = months.indexOf(name) + 1

    /** The label that applies: the closest one before the date, on its row or the row above. */
    fun isExpiry(at: Int): Boolean? {
        val rowStart = text.lastIndexOf('\n', at - 1) + 1
        fun closest(from: Int): Boolean? {
            val before = text.substring(from, at)
            val expiry = expiryLabel.findAll(before).lastOrNull()?.range?.last ?: -1
            val other = otherLabel.findAll(before).lastOrNull()?.range?.last ?: -1
            return if (expiry == other) null else expiry > other
        }
        return closest(rowStart) ?: if (rowStart == 0) null else closest(text.lastIndexOf('\n', rowStart - 2) + 1)
    }

    /** Patterns are tried from the most certain to the least, and each stretch of text is used once. */
    fun look(pattern: Regex, needsLabel: Boolean = false, read: (List<String>) -> Pair<LocalDate?, String?>) {
        for (match in pattern.findAll(text)) {
            if (taken.any { it.first <= match.range.last && match.range.first <= it.last }) continue
            val label = isExpiry(match.range.first)
            if (needsLabel && label != true) continue
            val (date, doubt) = read(match.groupValues.drop(1))
            if (date == null) continue
            taken += match.range
            found += DateReading(date.toEpochDay(), match.value.trim(), doubt) to label
        }
    }

    fun fromNumbers(a: String, b: String, c: String): Pair<LocalDate?, String?> {
        date(year(c), b.toInt(), a.toInt())?.let { return it to null }
        date(year(c), a.toInt(), b.toInt())?.let { return it to CHECK_ORDER }
        // Year first is rare, so it isn't used to explain away an impossible date such as 31/02/27.
        if (c.length == 2 && a.toInt() <= today.year % 100 + 3)
            date(year(a.padStart(2, '0')), b.toInt(), c.toInt())?.let { return it to CHECK_ORDER }
        return null to null
    }

    look(dayMonthYear) { (d, m, y) -> date(year(y), month(m), d.toInt()) to null }
    look(yearMonthDay) { (y, m, d) -> date(y.toInt(), month(m), d.toInt()) to null }
    look(monthDayYear) { (m, d, y) -> date(year(y), month(m), d.toInt()) to null }
    look(yearFirst) { (y, m, d) -> date(y.toInt(), m.toInt(), d.toInt()) to null }
    look(numbers) { (a, b, c) -> fromNumbers(a, b, c) }
    look(monthYearNumbers) { (m, y) -> lastDay(y.toInt(), m.toInt()) to NO_DAY }
    look(monthYear) { (m, y) -> lastDay(year(y), month(m)) to NO_DAY }
    look(dayMonth) { (d, m) ->
        // The next one, unless the last one was so recent that the food has more likely just expired.
        val next = (0..4).firstNotNullOfOrNull { date(today.year - 1 + it, month(m), d.toInt())?.takeIf { it >= today.minusDays(60) } }
        next to NO_YEAR
    }
    look(runTogether, needsLabel = true) { (a, b, c) -> fromNumbers(a, b, c) }

    val labelled = found.filter { it.second == true }.map { it.first }
    if (labelled.isNotEmpty()) {
        val first = labelled.minBy { it.day }
        return if (labelled.distinctBy { it.day }.size > 1) first.copy(doubt = SEVERAL) else first
    }
    val others = found.filter { it.second == null }.map { it.first }
    val last = others.maxByOrNull { it.day } ?: return null
    return if (others.distinctBy { it.day }.size > 1) last.copy(doubt = SEVERAL) else last
}

/** Accepts a date once several pictures in a row agree. Pictures with no date in them are ignored. */
class DateVote(private val needed: Int = 3) {
    private var day: Long? = null
    private var count = 0

    fun add(reading: DateReading?): Boolean {
        if (reading == null) return false
        count = if (reading.day == day) count + 1 else 1
        day = reading.day
        return count >= needed
    }

    fun clear() { day = null; count = 0 }
}
