package com.spendtracker.app.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spendtracker.app.domain.TransactionItem
import com.spendtracker.app.domain.budget.BudgetSummary
import com.spendtracker.app.domain.dashboard.CategoryChange
import com.spendtracker.app.domain.dashboard.MonthComparison
import com.spendtracker.app.domain.dashboard.MonthSummary
import com.spendtracker.app.domain.dashboard.TopCategory
import com.spendtracker.app.domain.goals.GoalProgress
import com.spendtracker.app.domain.goals.GoalStatus
import com.spendtracker.app.domain.recurring.OccurrenceStatus
import com.spendtracker.app.domain.recurring.RecurringOccurrence
import com.spendtracker.app.ui.components.AppCard
import com.spendtracker.app.ui.components.CategoryEmojiBox
import com.spendtracker.app.ui.components.EmptyState
import com.spendtracker.app.ui.components.PrimaryButton
import com.spendtracker.app.ui.components.SectionHeader
import com.spendtracker.app.ui.components.StatusChip
import com.spendtracker.app.ui.components.StatusTone
import com.spendtracker.app.ui.components.TransactionRowItem
import com.spendtracker.app.ui.theme.ScreenPadding
import com.spendtracker.app.ui.theme.Spacing
import com.spendtracker.app.ui.theme.SpendTrackerTheme
import com.spendtracker.app.ui.theme.screenContentPadding
import com.spendtracker.app.ui.util.CurrencyUtils
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

@Composable
fun DashboardRoute(
    viewModel: DashboardViewModel,
    onOpenBudget: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenCashFlow: () -> Unit,
    onOpenTransactions: () -> Unit,
    onOpenTransaction: (TransactionItem) -> Unit,
    onCategoryClick: (TransactionItem) -> Unit,
    modifier: Modifier = Modifier,
    onOpenRecurringItem: (itemId: Long) -> Unit = { onOpenRecurring() },
    onOpenGoal: (goalId: Long) -> Unit = { onOpenGoals() },
    onOpenTopCategory: (TopCategory) -> Unit = { onOpenCashFlow() }
) {
    val uiState: DashboardUiState by viewModel.uiState.collectAsStateWithLifecycle()
    DashboardScreen(
        uiState = uiState,
        onOpenBudget = onOpenBudget,
        onOpenRecurring = onOpenRecurring,
        onOpenReview = onOpenReview,
        onOpenGoals = onOpenGoals,
        onOpenCashFlow = onOpenCashFlow,
        onOpenTransactions = onOpenTransactions,
        onOpenTransaction = onOpenTransaction,
        onCategoryClick = onCategoryClick,
        modifier = modifier,
        onOpenRecurringItem = onOpenRecurringItem,
        onOpenGoal = onOpenGoal,
        onOpenTopCategory = onOpenTopCategory
    )
}

@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    onOpenBudget: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenCashFlow: () -> Unit,
    onOpenTransactions: () -> Unit,
    onOpenTransaction: (TransactionItem) -> Unit,
    onCategoryClick: (TransactionItem) -> Unit,
    modifier: Modifier = Modifier,
    onOpenRecurringItem: (itemId: Long) -> Unit = { onOpenRecurring() },
    onOpenGoal: (goalId: Long) -> Unit = { onOpenGoals() },
    onOpenTopCategory: (TopCategory) -> Unit = { onOpenCashFlow() }
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = screenContentPadding(),
        verticalArrangement = Arrangement.spacedBy(ScreenPadding.listItemSpacing)
    ) {
        item(key = "greeting") {
            GreetingHeader(today = uiState.today)
        }
        item(key = "month_summary") {
            MonthSummaryHero(summary = uiState.monthSummary, comparison = uiState.comparison, onClick = onOpenCashFlow)
        }
        uiState.comparison?.let { comparison ->
            item(key = "comparison") {
                ComparisonCard(comparison = comparison, onOpen = onOpenCashFlow)
            }
        }
        uiState.budget?.let { budget ->
            item(key = "budget") {
                BudgetCard(budget = budget, onOpen = onOpenBudget)
            }
        }
        if (uiState.reviewCount > 0) {
            item(key = "review") {
                ReviewCard(count = uiState.reviewCount, onOpen = onOpenReview)
            }
        }
        if (uiState.upcoming.isNotEmpty()) {
            item(key = "upcoming") {
                UpcomingCard(
                    items = uiState.upcoming,
                    today = uiState.today,
                    onOpen = onOpenRecurring,
                    onOpenItem = onOpenRecurringItem
                )
            }
        }
        if (uiState.topCategories.isNotEmpty()) {
            item(key = "top_categories") {
                TopCategoriesCard(
                    categories = uiState.topCategories,
                    onOpen = onOpenCashFlow,
                    onOpenCategory = onOpenTopCategory
                )
            }
        }
        if (uiState.goals.isNotEmpty()) {
            item(key = "goals") {
                GoalsCard(goals = uiState.goals, onOpen = onOpenGoals, onOpenGoal = onOpenGoal)
            }
        }
        item(key = "recent_header") {
            SectionHeader(
                title = "Recent transactions",
                actionLabel = "See all",
                actionIcon = Icons.Default.ChevronRight,
                onAction = onOpenTransactions
            )
        }
        if (uiState.recent.isEmpty()) {
            item(key = "recent_empty") {
                EmptyState(body = "No transactions yet. Add your first one to see it here.")
            }
        } else {
            item(key = "recent_list") {
                // TransactionRowItem insets itself by 16dp; cancel the list padding so rows line up with cards.
                Column(modifier = Modifier.fullBleed(ScreenPadding.horizontal.value.toInt())) {
                    uiState.recent.forEachIndexed { index, tx ->
                        TransactionRowItem(
                            tx = tx,
                            onClick = { onOpenTransaction(tx) },
                            onCategoryClick = { onCategoryClick(tx) },
                            isFirst = index == 0,
                            isLast = index == uiState.recent.lastIndex
                        )
                    }
                }
            }
        }
    }
}

/** Lets a child that adds its own horizontal padding line up with the list's content padding. */
private fun Modifier.fullBleed(extraHorizontalDp: Int): Modifier = this.layout { measurable, constraints ->
    val extra: Int = (extraHorizontalDp * 2).dp.roundToPx()
    val half: Int = extra / 2
    val width: Int = constraints.maxWidth
    val placeable = measurable.measure(
        constraints.copy(minWidth = width + extra, maxWidth = width + extra)
    )
    layout(width, placeable.height) {
        placeable.place(-half, 0)
    }
}

@Composable
private fun GreetingHeader(today: LocalDate) {
    val hour: Int = remember { java.time.LocalTime.now().hour }
    val greeting: String = when {
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
    val dateText: String = remember(today) {
        today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    }
    Column(modifier = Modifier.padding(horizontal = Spacing.xs), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = greeting,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = dateText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MonthSummaryHero(summary: MonthSummary, comparison: MonthComparison?, onClick: () -> Unit) {
    val monthName: String = summary.month.month.getDisplayName(DateTextStyle.FULL, Locale.getDefault())
    val showTrend: Boolean = comparison != null && comparison.hasPrevious && comparison.spentDeltaMinor != 0L
    MonthSummaryHeroCard(
        monthName = monthName,
        spentMinor = summary.spentMinor,
        incomeMinor = summary.incomeMinor,
        netMinor = summary.netRemainingMinor,
        carriedOverMinor = summary.carriedOverMinor,
        heldForNextMonthMinor = summary.heldForNextMonthMinor,
        onClick = onClick,
        trend = if (showTrend && comparison != null) {
            { SpendTrendLine(comparison) }
        } else {
            null
        }
    )
}

/** Standard dashboard card: header row (title + "See all" chevron) above [content]. */
@Composable
private fun DashboardCard(
    title: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String = "See all",
    content: @Composable () -> Unit
) {
    AppCard(modifier = modifier) {
        SectionHeader(
            title = title,
            actionLabel = actionLabel,
            actionIcon = Icons.Default.ChevronRight,
            onAction = onAction
        )
        content()
    }
}

@Composable
private fun BudgetCard(budget: BudgetSummary, onOpen: () -> Unit) {
    val finance = SpendTrackerTheme.finance
    val left: Long = budget.leftToSpendMinor
    val available: Long = left + budget.totalSpentBudgetedMinor
    val fraction: Float = if (available <= 0L) {
        if (budget.totalSpentBudgetedMinor > 0L) 1f else 0f
    } else {
        (budget.totalSpentBudgetedMinor.toFloat() / available.toFloat()).coerceIn(0f, 1f)
    }
    val isOver: Boolean = left < 0L
    val barColor = if (isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    DashboardCard(title = "Budget", onAction = onOpen) {
        Text(
            text = if (isOver) "Over budget" else "Left to spend",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = CurrencyUtils.formatMinor(kotlin.math.abs(left)),
            style = MaterialTheme.typography.headlineMedium,
            color = if (isOver) finance.expense else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
        Spacer(Modifier.height(Spacing.md))
        ProgressWithMarker(
            progress = fraction,
            marker = budget.monthProgress.coerceIn(0.02f, 0.98f),
            color = barColor
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = "${CurrencyUtils.formatMinor(budget.totalSpentBudgetedMinor)} of ${CurrencyUtils.formatMinor(available.coerceAtLeast(0L))} spent",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReviewCard(count: Int, onOpen: () -> Unit) {
    AppCard(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (count == 1) "1 transaction to review" else "$count transactions to review",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Check categories and amounts",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                )
            }
            PrimaryButton(text = "Review", onClick = onOpen)
        }
    }
}

/** Full-width clickable row with a rounded ripple; the vertical padding keeps a 48dp+ target. */
@Composable
private fun Modifier.tappableRow(onClickLabel: String, onClick: () -> Unit): Modifier =
    this
        .fillMaxWidth()
        .clip(MaterialTheme.shapes.small)
        .clickable(onClickLabel = onClickLabel, onClick = onClick)
        .padding(vertical = Spacing.xs)

@Composable
private fun UpcomingCard(
    items: List<RecurringOccurrence>,
    today: LocalDate,
    onOpen: () -> Unit,
    onOpenItem: (Long) -> Unit
) {
    DashboardCard(title = "Upcoming", onAction = onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            items.forEach { occurrence ->
                UpcomingRow(occurrence = occurrence, today = today, onClick = { onOpenItem(occurrence.itemId) })
            }
        }
    }
}

@Composable
private fun UpcomingRow(occurrence: RecurringOccurrence, today: LocalDate, onClick: () -> Unit) {
    val overdue: Boolean = occurrence.status == OccurrenceStatus.OVERDUE
    val date: LocalDate = occurrence.expectedDate
    val monthAbbrev: String = date.month.getDisplayName(DateTextStyle.SHORT, Locale.getDefault())
    val finance = SpendTrackerTheme.finance
    Row(
        modifier = Modifier.tappableRow(onClickLabel = "Edit recurring payment", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (overdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (overdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
        ) {
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
                Text(text = monthAbbrev, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = occurrence.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = when {
                    overdue -> "Overdue"
                    date == today -> "Due today"
                    date == today.plusDays(1) -> "Due tomorrow"
                    else -> "Due ${date.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.getDefault())}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = CurrencyUtils.formatMinor(occurrence.expectedAmountMinor),
            style = MaterialTheme.typography.titleMedium,
            color = if (occurrence.isIncome) finance.income else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun TopCategoriesCard(
    categories: List<TopCategory>,
    onOpen: () -> Unit,
    onOpenCategory: (TopCategory) -> Unit
) {
    DashboardCard(title = "Top spending", onAction = onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            categories.forEach { category ->
                Row(
                    modifier = Modifier.tappableRow(onClickLabel = "Show ${category.name} transactions") {
                        onOpenCategory(category)
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    CategoryEmojiBox(emoji = category.emoji, colorHex = category.colorHex, size = 40.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = category.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                text = CurrencyUtils.formatMinor(category.amountMinor),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        LinearProgressIndicator(
                            progress = { category.share.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalsCard(goals: List<GoalProgress>, onOpen: () -> Unit, onOpenGoal: (Long) -> Unit) {
    DashboardCard(title = "Goals", onAction = onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            goals.forEach { goal ->
                Row(
                    modifier = Modifier.tappableRow(onClickLabel = "Open ${goal.name}") { onOpenGoal(goal.goalId) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    CategoryEmojiBox(emoji = goal.emoji, colorHex = goal.colorHex, size = 40.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = goal.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                text = if (goal.status == GoalStatus.COMPLETE) {
                                    "Complete"
                                } else {
                                    "${(goal.fraction.coerceIn(0f, 1f) * 100).toInt()}%"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        LinearProgressIndicator(
                            progress = { goal.fraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        Text(
                            text = "${CurrencyUtils.formatMinor(goal.savedMinor)} of ${CurrencyUtils.formatMinor(goal.targetMinor)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Month-over-month comparison
// ---------------------------------------------------------------------------------------------

private fun monthName(month: java.time.YearMonth): String =
    month.month.getDisplayName(DateTextStyle.FULL, Locale.getDefault())

private fun shortMonthName(month: java.time.YearMonth): String =
    month.month.getDisplayName(DateTextStyle.SHORT, Locale.getDefault())

/** "£120.50 less than this time in October" under the hero amount. */
@Composable
private fun SpendTrendLine(comparison: MonthComparison) {
    val finance = SpendTrackerTheme.finance
    val spentLess: Boolean = comparison.spentDeltaMinor < 0L
    val container = if (spentLess) finance.surplusContainer else finance.deficitContainer
    val content = if (spentLess) finance.onSurplusContainer else finance.onDeficitContainer
    val amount: String = CurrencyUtils.formatMinor(kotlin.math.abs(comparison.spentDeltaMinor))
    val word: String = if (spentLess) "less" else "more"
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Row(
            modifier = Modifier.padding(start = Spacing.sm, end = Spacing.md, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (spentLess) Icons.Default.TrendingDown else Icons.Default.TrendingUp,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "$amount $word than this time in ${monthName(comparison.previousMonth)}",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun ComparisonCard(comparison: MonthComparison, onOpen: () -> Unit) {
    DashboardCard(title = "Compared with last month", onAction = onOpen, actionLabel = "Details") {
        val current: String = shortMonthName(comparison.month)
        val previous: String = shortMonthName(comparison.previousMonth)
        val days: Int = comparison.dayOfMonth
        Text(
            text = if (days > 0) "1–$days $current vs 1–$days $previous" else "$current vs $previous",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(Spacing.md))
        if (!comparison.hasPrevious) {
            Text(
                text = "Nothing recorded in ${monthName(comparison.previousMonth)} yet. " +
                    "Comparisons appear once there is a month of history.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@DashboardCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            ComparisonMetricRow(
                label = "Spending",
                currentMinor = comparison.spentMinor,
                previousMinor = comparison.previousSpentMinor,
                deltaMinor = comparison.spentDeltaMinor,
                higherIsGood = false
            )
            ComparisonMetricRow(
                label = "Income",
                currentMinor = comparison.incomeMinor,
                previousMinor = comparison.previousIncomeMinor,
                deltaMinor = comparison.incomeDeltaMinor,
                higherIsGood = true
            )
            ComparisonMetricRow(
                label = "Saved",
                currentMinor = comparison.savedMinor,
                previousMinor = comparison.previousSavedMinor,
                deltaMinor = comparison.savedDeltaMinor,
                higherIsGood = true
            )
        }
        if (comparison.increased.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.lg))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(Spacing.md))
            SectionHeader(title = "Spending more on", small = true)
            comparison.increased.forEach { CategoryChangeRow(it) }
        }
        if (comparison.decreased.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.lg))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(Spacing.md))
            SectionHeader(title = "Spending less on", small = true)
            comparison.decreased.forEach { CategoryChangeRow(it) }
        }
    }
}

@Composable
private fun ComparisonMetricRow(
    label: String,
    currentMinor: Long,
    previousMinor: Long,
    deltaMinor: Long,
    higherIsGood: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = "${CurrencyUtils.formatMinor(currentMinor)} vs ${CurrencyUtils.formatMinor(previousMinor)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DeltaChip(deltaMinor = deltaMinor, changeFraction = null, higherIsGood = higherIsGood)
    }
}

@Composable
private fun CategoryChangeRow(change: CategoryChange) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        CategoryEmojiBox(emoji = change.emoji, colorHex = change.colorHex, size = 36.dp, emojiSize = 18.sp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = change.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${CurrencyUtils.formatMinor(change.currentMinor)} vs ${CurrencyUtils.formatMinor(change.previousMinor)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DeltaChip(deltaMinor = change.deltaMinor, changeFraction = change.changeFraction, higherIsGood = false)
    }
}

/**
 * Signed change with an arrow, as a [StatusChip]. Tone shows whether the move is good for
 * the user: for spending a decrease is good, for income and savings an increase is good.
 */
@Composable
private fun DeltaChip(deltaMinor: Long, changeFraction: Float?, higherIsGood: Boolean) {
    val isUp: Boolean = deltaMinor > 0L
    val neutral: Boolean = deltaMinor == 0L
    val good: Boolean = if (higherIsGood) isUp else !isUp
    val tone: StatusTone = when {
        neutral -> StatusTone.Neutral
        good -> StatusTone.Positive
        else -> StatusTone.Negative
    }
    val amount: String = CurrencyUtils.formatMinor(kotlin.math.abs(deltaMinor))
    val percent: String = changeFraction?.let { " · ${kotlin.math.abs(kotlin.math.round(it * 100f)).toInt()}%" } ?: ""
    val arrow: String = if (isUp) "↑ " else "↓ "
    StatusChip(
        text = if (neutral) "No change" else arrow + amount + percent,
        tone = tone
    )
}
