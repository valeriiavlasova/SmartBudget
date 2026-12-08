package pl.edu.finanseosobiste

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import pl.edu.finanseosobiste.notifications.LimitCheckWorker
import pl.edu.finanseosobiste.notifications.NotificationHelper
import java.util.concurrent.TimeUnit

class FinanseApplication : Application(), androidx.work.Configuration.Provider {

    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().build()

    val repository: pl.edu.finanseosobiste.data.FinanceRepository by lazy { pl.edu.finanseosobiste.data.BudgetRepository(pl.edu.finanseosobiste.data.AppDatabase.getInstance(this)) }

    override fun onCreate() {
        super.onCreate()
        val freshInstall=!getDatabasePath("finanse_osobiste_db").exists()
        val prefs=pl.edu.finanseosobiste.ui.AppSettings.preferences(this)
        if (!prefs.getBoolean("fresh_mint_v1", false)) prefs.edit().putInt("theme", 0).putBoolean("dark", false).putBoolean("fresh_mint_v1", true).apply()
        if(freshInstall) prefs.edit().putBoolean("professor_v2_seen",true).putBoolean("setup_pending",true).apply()
        pl.edu.finanseosobiste.ui.AppSettings.configureMoney(this)
        NotificationHelper(this).createNotificationChannel()
        schedulePeriodicLimitCheck()
    }

    private fun schedulePeriodicLimitCheck() {
        val workRequest = PeriodicWorkRequestBuilder<LimitCheckWorker>(
            12, TimeUnit.HOURS
        ).setInitialDelay(12,TimeUnit.HOURS).build()

        WorkManager.getInstance(this).cancelUniqueWork("PeriodicBudgetLimitCheck")
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "PeriodicBudgetLimitCheck_v2",
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }
}
