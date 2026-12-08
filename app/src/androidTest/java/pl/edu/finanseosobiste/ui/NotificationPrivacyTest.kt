package pl.edu.finanseosobiste.ui

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.notifications.NotificationHelper
import pl.edu.finanseosobiste.util.BudgetLimitCalculator

@RunWith(AndroidJUnit4::class)
class NotificationPrivacyTest {
    @Test fun enabledAppLockRedactsBudgetAmountsAndHidesLockscreenNotification() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        if(Build.VERSION.SDK_INT>=33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName,android.Manifest.permission.POST_NOTIFICATIONS)
        val prefs=AppSettings.preferences(context)
        val oldLock=prefs.getBoolean("app_lock",false)
        val oldAlerts=prefs.getBoolean("notify_limits",true)
        val manager=context.getSystemService(NotificationManager::class.java)
        val helper=NotificationHelper(context)
        Assume.assumeTrue(manager.areNotificationsEnabled())
        Assume.assumeTrue(manager.getNotificationChannel(NotificationHelper.CHANNEL_ID).importance!=NotificationManager.IMPORTANCE_NONE)
        val history=context.getSharedPreferences("budget_alert_history",android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("app_lock",true).putBoolean("notify_limits",true).commit()
        history.edit().clear().commit()
        try {
            helper.sendGlobalBudgetAlert(BudgetLimitCalculator.evaluateLimit(80000,100000))
            var notification: Notification?=null
            for(i in 0..50) {
                notification=manager.activeNotifications.firstOrNull { it.id==9001 }?.notification
                if(notification!=null) break
                Thread.sleep(50)
            }
            assertNotNull(notification)
            assertEquals(Notification.VISIBILITY_SECRET,notification!!.visibility)
            assertEquals(AppSettings.localized(context).getString(R.string.lock_prompt),notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
            assertFalse(notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("800"))
        } finally {
            manager.cancel(9001)
            prefs.edit().putBoolean("app_lock",oldLock).putBoolean("notify_limits",oldAlerts).commit()
            history.edit().clear().commit()
        }
    }
}
