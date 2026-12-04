package com.spendtracker.app

import android.content.Context
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.spendtracker.app.data.AppDatabase
import com.spendtracker.app.data.BackupRepository
import com.spendtracker.app.data.PlanningRepository
import com.spendtracker.app.data.SpendRepository
import com.spendtracker.app.data.UserPreferences
import com.spendtracker.app.ui.AddTransactionViewModel
import com.spendtracker.app.ui.AnalyticsViewModel
import com.spendtracker.app.ui.SettingsViewModel
import com.spendtracker.app.ui.TransactionsViewModel

class AppContainer(context: Context) {
    val db = AppDatabase.get(context)
    val preferences = UserPreferences(context).also {
        // The currency symbol picked in Settings applies to every amount in the app.
        com.spendtracker.app.ui.util.CurrencyUtils.symbolOverride = it.currencySymbol
    }
    val repository = SpendRepository(db.transactionDao(), db.accountDao(), db.catalogDao())
    val planningRepository = PlanningRepository(db.planningDao())
    val backupRepository = BackupRepository(db)

    val viewModelFactory = viewModelFactory {
        initializer { AnalyticsViewModel(repository, preferences) }
        initializer { AddTransactionViewModel(repository) }
        initializer { SettingsViewModel(repository, preferences, backupRepository) }
        initializer { TransactionsViewModel(repository, preferences) }
        initializer { com.spendtracker.app.ui.ComparisonViewModel(repository) }
        initializer { com.spendtracker.app.ui.dashboard.DashboardViewModel(repository, planningRepository, preferences) }
        initializer { com.spendtracker.app.ui.budget.BudgetViewModel(repository, planningRepository, preferences) }
        initializer { com.spendtracker.app.ui.cashflow.CashFlowViewModel(repository, preferences) }
        initializer { com.spendtracker.app.ui.recurring.RecurringViewModel(repository, planningRepository) }
        initializer { com.spendtracker.app.ui.goals.GoalsViewModel(planningRepository) }
        initializer { com.spendtracker.app.ui.review.ReviewViewModel(repository) }
    }
}
