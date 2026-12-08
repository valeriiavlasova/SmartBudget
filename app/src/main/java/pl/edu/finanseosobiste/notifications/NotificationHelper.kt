package pl.edu.finanseosobiste.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.ui.MainActivity
import pl.edu.finanseosobiste.util.BudgetLimitCalculator
import pl.edu.finanseosobiste.util.LimitEvaluation
import pl.edu.finanseosobiste.util.LimitStatus

class NotificationHelper(private val baseContext: Context) {
    private val context get() = pl.edu.finanseosobiste.ui.AppSettings.localized(baseContext)

    companion object {
        const val CHANNEL_ID = "budget_limit_alerts_channel"
        const val MONEY_CHANNEL_ID = "money_actions_channel"
        private const val GLOBAL_NOTIFICATION_ID = 9001
    }

    init {
        createNotificationChannel()
    }

    fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = context.getString(R.string.notif_channel_name)
            val descriptionText = context.getString(R.string.notif_channel_desc)
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                enableVibration(true)
            }
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
            notificationManager.deleteNotificationChannel(MONEY_CHANNEL_ID)
        }
    }

    fun sendCategoryLimitAlert(
        categoryId: Long,
        categoryName: String,
        evaluation: LimitEvaluation
    ) {
        if (!pl.edu.finanseosobiste.ui.AppSettings.preferences(context).getBoolean("notify_limits", true)) return
        if (evaluation.status == LimitStatus.SAFE) return
        if (!hasNotificationPermission()) return

        val spentFormatted = BudgetLimitCalculator.formatCurrency(evaluation.spent)
        val limitFormatted = BudgetLimitCalculator.formatCurrency(evaluation.limit)

        val (title, message) = when (evaluation.status) {
            LimitStatus.EXCEEDED -> {

                context.getString(R.string.notif_exceeded_title) to
                    context.getString(R.string.alert_category, pl.edu.finanseosobiste.ui.AppSettings.category(context, categoryName), evaluation.percentage, spentFormatted, limitFormatted)
            }
            LimitStatus.WARNING -> {
                context.getString(R.string.notif_warning_title) to
                    context.getString(R.string.alert_category, pl.edu.finanseosobiste.ui.AppSettings.category(context, categoryName), evaluation.percentage, spentFormatted, limitFormatted)
            }
            LimitStatus.SAFE -> return
        }

        if(alreadySent("category_$categoryId",evaluation.status)) return
        if(showNotification(
            notificationId = (1000 + categoryId).toInt(),
            title = title,
            message = message
        )) markSent("category_$categoryId",evaluation.status)
    }

    fun sendGlobalBudgetAlert(evaluation: LimitEvaluation) {
        if (!pl.edu.finanseosobiste.ui.AppSettings.preferences(context).getBoolean("notify_limits", true)) return
        if (evaluation.status == LimitStatus.SAFE) return
        if (!hasNotificationPermission()) return

        val spentFormatted = BudgetLimitCalculator.formatCurrency(evaluation.spent)
        val limitFormatted = BudgetLimitCalculator.formatCurrency(evaluation.limit)

        val (title, message) = when (evaluation.status) {
            LimitStatus.EXCEEDED -> {

                context.getString(R.string.notif_exceeded_title) to
                    context.getString(R.string.alert_global, evaluation.percentage, spentFormatted, limitFormatted)
            }
            LimitStatus.WARNING -> {
                context.getString(R.string.notif_warning_title) to
                    context.getString(R.string.alert_global, evaluation.percentage, spentFormatted, limitFormatted)
            }
            LimitStatus.SAFE -> return
        }

        if(alreadySent("global",evaluation.status)) return
        if(showNotification(
            notificationId = GLOBAL_NOTIFICATION_ID,
            title = title,
            message = message
        )) markSent("global",evaluation.status)
    }

    private fun alreadySent(scope: String,status: LimitStatus): Boolean {
        val key="${java.time.YearMonth.now()}_${scope}_$status"
        val prefs=context.getSharedPreferences("budget_alert_history",Context.MODE_PRIVATE)
        if(prefs.getBoolean(key,false)) return true
        return false
    }
    private fun markSent(scope: String,status: LimitStatus) {
        context.getSharedPreferences("budget_alert_history",Context.MODE_PRIVATE).edit().putBoolean("${java.time.YearMonth.now()}_${scope}_$status",true).apply()
    }
    private fun showNotification(notificationId: Int, title: String, message: String,
        channelId: String = CHANNEL_ID, tag: String? = null): Boolean {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val locked=pl.edu.finanseosobiste.ui.AppSettings.preferences(context).getBoolean("app_lock",false)
        val detail=if(locked) context.getString(R.string.lock_prompt) else message
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(if (channelId == CHANNEL_ID) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(if(locked) NotificationCompat.VISIBILITY_SECRET else NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        try {
            NotificationManagerCompat.from(context).notify(tag, notificationId, builder.build())
            return true
        } catch (_: SecurityException) {
            return false
        }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}

