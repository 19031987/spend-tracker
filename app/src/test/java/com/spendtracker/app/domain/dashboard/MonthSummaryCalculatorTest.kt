package com.spendtracker.app.domain.dashboard

import com.spendtracker.app.data.TransactionType
import com.spendtracker.app.domain.TransactionItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MonthSummaryCalculatorTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val november: YearMonth = YearMonth.of(2026, 11)
    private var nextId: Long = 1L

    private fun ts(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(zone).toInstant().toEpochMilli() + 3_600_000L

    private fun tx(
        type: TransactionType,
        amount: Long,
        date: LocalDate,
        categoryKey: String? = "GROCERIES",
        name: String = "Groceries",
        exclude: Boolean = false
    ): TransactionItem = TransactionItem(
        id = nextId++,
        type = type,
        amountMinor = amount,
        accountId = 1L,
        accountName = "Chase",
        categoryKey = categoryKey,
        categoryName = name,
        categoryEmoji = "🛒",
        categoryColorHex = "#112233",
        timestamp = ts(date.year, date.monthValue, date.dayOfMonth),
        excludeFromSpending = exclude
    )

    @Test
    fun `summarize splits spend income and carried over`() {
        val items = listOf(
            tx(TransactionType.INCOME, 300_000, LocalDate.of(2026, 10, 1)),
            tx(TransactionType.EXPENSE, 120_000, LocalDate.of(2026, 10, 15)),
            tx(TransactionType.INCOME, 250_000, LocalDate.of(2026, 11, 1)),
            tx(TransactionType.EXPENSE, 40_000, LocalDate.of(2026, 11, 3)),
            tx(TransactionType.EXPENSE, 10_000, LocalDate.of(2026, 11, 30))
        )
        val summary = MonthSummaryCalculator.summarize(items, november, zone)
        assertEquals(50_000L, summary.spentMinor)
        assertEquals(250_000L, summary.incomeMinor)
        assertEquals(180_000L, summary.carriedOverMinor)
        assertEquals(380_000L, summary.netRemainingMinor)
    }

    @Test
    fun `summarize ignores excluded transfers and later months`() {
        val items = listOf(
            tx(TransactionType.EXPENSE, 5_000, LocalDate.of(2026, 11, 2), exclude = true),
            tx(TransactionType.EXPENSE, 7_000, LocalDate.of(2026, 11, 2), categoryKey = "INTERNAL_TRANSFER"),
            tx(TransactionType.TRANSFER, 9_000, LocalDate.of(2026, 11, 2), categoryKey = null),
            tx(TransactionType.INCOME, 8_000, LocalDate.of(2026, 11, 2), exclude = true),
            tx(TransactionType.EXPENSE, 3_000, LocalDate.of(2026, 12, 1))
        )
        val summary = MonthSummaryCalculator.summarize(items, november, zone)
        assertEquals(0L, summary.spentMinor)
        assertEquals(0L, summary.incomeMinor)
        assertEquals(0L, summary.carriedOverMinor)
    }

    @Test
    fun `carried over can be negative`() {
        val items = listOf(
            tx(TransactionType.EXPENSE, 20_000, LocalDate.of(2026, 9, 10)),
            tx(TransactionType.INCOME, 5_000, LocalDate.of(2026, 9, 11))
        )
        val summary = MonthSummaryCalculator.summarize(items, november, zone)
        assertEquals(-15_000L, summary.carriedOverMinor)
        assertEquals(-15_000L, summary.netRemainingMinor)
    }

    @Test
    fun `month boundaries are inclusive of the first and last day`() {
        val items = listOf(
            tx(TransactionType.EXPENSE, 100, LocalDate.of(2026, 11, 1)),
            tx(TransactionType.EXPENSE, 200, LocalDate.of(2026, 11, 30)),
            tx(TransactionType.EXPENSE, 400, LocalDate.of(2026, 10, 31))
        )
        val summary = MonthSummaryCalculator.summarize(items, november, zone)
        assertEquals(300L, summary.spentMinor)
        assertEquals(-400L, summary.carriedOverMinor)
    }

    @Test
    fun `topCategories sorts descending with shares and respects limit`() {
        val items = listOf(
            tx(TransactionType.EXPENSE, 6_000, LocalDate.of(2026, 11, 2), "RENT", "Rent"),
            tx(TransactionType.EXPENSE, 3_000, LocalDate.of(2026, 11, 3), "GROCERIES", "Groceries"),
            tx(TransactionType.EXPENSE, 1_000, LocalDate.of(2026, 11, 4), "GROCERIES", "Groceries"),
            tx(TransactionType.EXPENSE, 500, LocalDate.of(2026, 11, 5), "FUN", "Fun"),
            tx(TransactionType.EXPENSE, 9_999, LocalDate.of(2026, 10, 5), "RENT", "Rent"),
            tx(TransactionType.INCOME, 9_999, LocalDate.of(2026, 11, 5), "SALARY", "Salary")
        )
        val top = MonthSummaryCalculator.topCategories(items, november, zone, limit = 2)
        assertEquals(listOf("RENT", "GROCERIES"), top.map { it.categoryKey })
        assertEquals(6_000L, top[0].amountMinor)
        assertEquals(4_000L, top[1].amountMinor)
        assertEquals(6_000f / 10_500f, top[0].share, 0.0001f)
    }

    @Test
    fun `topCategories is empty without spending and null key falls back`() {
        assertTrue(MonthSummaryCalculator.topCategories(emptyList(), november, zone).isEmpty())
        val items = listOf(tx(TransactionType.EXPENSE, 100, LocalDate.of(2026, 11, 2), categoryKey = null, name = "Other"))
        val top = MonthSummaryCalculator.topCategories(items, november, zone)
        assertEquals("OTHER_EXPENSE", top.single().categoryKey)
        assertEquals(1f, top.single().share, 0.0001f)
    }

    // D22: refunds reduce spending and are not income.
    @Test
    fun `refunds reduce spend and are not counted as income`() {
        val refund = tx(TransactionType.INCOME, 2_000, LocalDate.of(2026, 11, 9), categoryKey = "OTHER_INCOME", name = "Other income")
            .copy(merchant = "Tesco", note = "Captured from Chase alert: Refund from Tesco")
        val items = listOf(
            tx(TransactionType.INCOME, 250_000, LocalDate.of(2026, 11, 1), categoryKey = "SALARY", name = "Salary"),
            tx(TransactionType.EXPENSE, 10_000, LocalDate.of(2026, 11, 3)).copy(merchant = "Tesco"),
            refund
        )
        val summary = MonthSummaryCalculator.summarize(items, november, zone)
        assertEquals(8_000L, summary.spentMinor)
        assertEquals(250_000L, summary.incomeMinor)
        val top = MonthSummaryCalculator.topCategories(items, november, zone)
        assertEquals(1, top.size)
        assertEquals("GROCERIES", top.single().categoryKey)
        assertEquals(8_000L, top.single().amountMinor)
    }

    private fun salary(amount: Long, date: LocalDate): TransactionItem =
        tx(TransactionType.INCOME, amount, date, categoryKey = "SALARY", name = "Salary")

    @Test
    fun `late salary counts as income of the next month`() {
        val items = listOf(
            salary(300_000, LocalDate.of(2026, 9, 28)),
            tx(TransactionType.EXPENSE, 100_000, LocalDate.of(2026, 10, 10)),
            salary(310_000, LocalDate.of(2026, 10, 28)),
            tx(TransactionType.EXPENSE, 40_000, LocalDate.of(2026, 11, 3)),
            salary(320_000, LocalDate.of(2026, 11, 27))
        )
        val summary = MonthSummaryCalculator.summarize(items, november, zone, salaryCutoffDay = 25)
        // October's salary is November's income; September's (less October's spend) is carried over.
        assertEquals(310_000L, summary.incomeMinor)
        assertEquals(40_000L, summary.spentMinor)
        assertEquals(200_000L, summary.carriedOverMinor)
        assertEquals(470_000L, summary.netRemainingMinor)
        // November's own late salary waits for December.
        assertEquals(320_000L, summary.heldForNextMonthMinor)

        val december = MonthSummaryCalculator.summarize(items, november.plusMonths(1), zone, salaryCutoffDay = 25)
        assertEquals(320_000L, december.incomeMinor)
        assertEquals(470_000L, december.carriedOverMinor)
        assertEquals(0L, december.heldForNextMonthMinor)
    }

    @Test
    fun `late salary rule leaves early salary other income and the off setting alone`() {
        val items = listOf(
            // Before the cut-off day: stays in October.
            salary(300_000, LocalDate.of(2026, 10, 24)),
            // Late, but not Salary: stays in October.
            tx(TransactionType.INCOME, 5_000, LocalDate.of(2026, 10, 30), categoryKey = "OTHER_INCOME", name = "Other"),
            // On the cut-off day: moves to November.
            salary(1_000, LocalDate.of(2026, 10, 25))
        )
        val on = MonthSummaryCalculator.summarize(items, november, zone, salaryCutoffDay = 25)
        assertEquals(1_000L, on.incomeMinor)
        assertEquals(305_000L, on.carriedOverMinor)

        val off = MonthSummaryCalculator.summarize(items, november, zone, salaryCutoffDay = 0)
        assertEquals(0L, off.incomeMinor)
        assertEquals(306_000L, off.carriedOverMinor)
        assertEquals(0L, off.heldForNextMonthMinor)
    }

    @Test
    fun `december late salary moves into january of the next year`() {
        val items = listOf(salary(300_000, LocalDate.of(2026, 12, 31)))
        val january = MonthSummaryCalculator.summarize(items, YearMonth.of(2027, 1), zone, salaryCutoffDay = 25)
        assertEquals(300_000L, january.incomeMinor)
        assertEquals(0L, january.carriedOverMinor)
    }
}
