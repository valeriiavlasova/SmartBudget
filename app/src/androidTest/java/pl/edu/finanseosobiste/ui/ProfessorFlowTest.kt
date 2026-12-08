package pl.edu.finanseosobiste.ui

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.Espresso.*
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.matcher.RootMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.data.*
import pl.edu.finanseosobiste.util.*

@RunWith(AndroidJUnit4::class)
class ProfessorFlowTest {
    @Test fun polishSavingsPickerAndCurrencyWarningKeepExactAccountAmounts() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        if(android.os.Build.VERSION.SDK_INT>=33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName,android.Manifest.permission.POST_NOTIFICATIONS)
        val before=java.io.ByteArrayOutputStream().also { DataFiles.backup(context,it) }.toByteArray()
        val prefs=AppSettings.preferences(context)
        val wasLocked=prefs.getBoolean("app_lock",false)
        prefs.edit().putBoolean("app_lock",false).putBoolean("professor_v2_seen",true).putString("language","pl").putString("currency","PLN").commit()
        val database=AppDatabase.getInstance(context)
        val repository=(context.applicationContext as pl.edu.finanseosobiste.FinanseApplication).repository
        runBlocking {
            database.financeDao().addAccount(Account(900002,"UI wallet",1000))
            repository.addGoal(SavingsGoal(900001,"UI goal",10000))
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withId(R.id.nav_dashboard)).check(matches(withContentDescription("Wydatki")))
                onView(withId(R.id.nav_planner)).perform(click())
                fun contribution(amount: String,withdraw: Boolean) {
                    onView(allOf(withText("Wpłać / wypłać"),withParent(hasDescendant(withText("UI goal"))))).perform(scrollTo(),click())
                    onView(withContentDescription("Konto")).inRoot(isDialog()).perform(click())
                    onData(equalTo("UI wallet")).inAdapterView(isAssignableFrom(android.widget.ListView::class.java)).inRoot(isPlatformPopup()).perform(click())
                    if(withdraw) {
                        onView(withContentDescription("Wpłać / wypłać")).inRoot(isDialog()).perform(click())
                        onData(equalTo("Wypłać oszczędności")).inAdapterView(isAssignableFrom(android.widget.ListView::class.java)).inRoot(isPlatformPopup()).perform(click())
                    }
                    onView(withHint("Kwota (PLN)")).perform(replaceText(amount),androidx.test.espresso.action.ViewActions.closeSoftKeyboard())
                    onView(withText("Zapisz")).perform(click())
                }
                fun waitSaved(value: Long) {
                    var saved=false
                    for(i in 0..199) {
                        saved=runBlocking { database.budgetDao().goal(900001)?.saved==value }
                        if(saved) break
                        onIdle();Thread.sleep(25)
                    }
                    assertTrue("Goal and account must update",saved)
                    var dismissed=false
                    for(i in 0..199) {
                        scenario.onActivity { activity ->
                            val model=androidx.lifecycle.ViewModelProvider(activity,AppViewModelFactory.from(activity))[BudgetViewModel::class.java]
                            dismissed=model.busy.value!=true && !model.drafts.showing
                        }
                        if(dismissed) break
                        Thread.sleep(25)
                    }
                    assertTrue("Wait for confirmed save and closed form",dismissed)
                }
                contribution("1,23",false);waitSaved(123)
                assertEquals(877L,runBlocking { database.financeDao().balanceSnapshot().first { it.id==900002L }.balanceMinor })
                contribution("0,23",true);waitSaved(100)
                assertEquals(900L,runBlocking { database.financeDao().balanceSnapshot().first { it.id==900002L }.balanceMinor })
                val more=AppSettings.localized(context).getString(androidx.appcompat.R.string.abc_action_menu_overflow_description)
                onView(withContentDescription(more)).perform(click())
                onView(withText("Ustawienia")).inRoot(isPlatformPopup()).perform(click())
                onView(withText("Waluta wyświetlania / symbol")).perform(click())
                onView(withText("USD")).perform(click())
                onView(withText(containsString("Wszystkie kwoty pozostaną bez zmian"))).check(matches(isDisplayed()))
                onView(withText("Anuluj")).perform(click())
                assertEquals("PLN",prefs.getString("currency",null))
                assertEquals(900L,runBlocking { database.financeDao().balanceSnapshot().first { it.id==900002L }.balanceMinor })
            }
        } finally {
            DataFiles.restoreBytes(context,before)
            prefs.edit().putBoolean("app_lock",wasLocked).commit()
        }
    }

    @Test fun accessGateFailsClosedIfPhoneCredentialWasRemoved() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        Assume.assumeFalse(context.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure)
        val prefs=AppSettings.preferences(context)
        val before=prefs.getBoolean("app_lock",false)
        prefs.edit().putBoolean("app_lock",true).commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED,scenario.state)
            }
        } finally { prefs.edit().putBoolean("app_lock",before).commit() }
    }
}
