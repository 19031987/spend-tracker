# HANDOFF

## Goal
Salary arrives at the end of the month, so count it as income of the NEXT month (user chose: from day 25, adjustable in Settings; Salary category only; every screen).

## Done
- Commit "Count late-month salary as next month's income (v2.6.0)" on `ccr-fc4ccac0-b1934o`:
  - Rule: `incomeTimestamp` / `incomeMonth` in `domain/MonthMath.kt` (`SALARY` income on/after the cut-off day counts from the 1st of next month; 0 = off).
  - Applied in `MonthSummaryCalculator`, `BudgetCalculator`, `CashFlowCalculator`, `MonthComparison`, `AnalyticsViewModel.buildState` (month/year only), Transactions summary + account cards (`SpendTrackerScreen.kt` now uses `MonthSummaryCalculator`).
  - Setting `UserPreferences.salaryCutoffDay` (default 25) + switch and day chips in `ui/settings/PreferencesSection.kt`; passed to view models via `AppContainer`.
  - Hero card row "Salary kept for next month" (`ui/dashboard/MonthSummary.kt`).
  - Tests added in `MonthSummaryCalculatorTest`, `CashFlowCalculatorTest`, `MonthComparisonCalculatorTest`.
  - Version 2.6.0 (code 41).

## In progress
Nothing half-edited.

## Next steps
1. Kotlin was NOT compiled or tested here (no Android SDK). Open a PR (only if the user asks) so CI runs `:app:testReleaseUnitTest`; fix any compile/test failures.
2. Optional: add tests for `BudgetCalculator` income and `AnalyticsViewModel.buildState` with `salaryCutoffDay`.

## Key files
See "Done". CI: `.github/workflows/build-apk.yml` (runs on PRs to main and pushes to main).

## Open questions / gotchas
- The setting is ON by default (day 25).
- The balance pill excludes late salary that is waiting for next month; it is shown on its own row.
- Account cards / Transactions card now clamp month spend at 0 like Home (only differs when refunds exceed spend).
- Python mirror tests pass (153); they do not cover this logic.
