package pl.edu.finanseosobiste.ui

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.*
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.matcher.RootMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.ViewModelProvider
import org.hamcrest.Matchers.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.util.DataFiles
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class ReviewFlowTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var before: ByteArray
    private var locked=false
    @Before fun setup() {
        if(android.os.Build.VERSION.SDK_INT>=33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName,android.Manifest.permission.POST_NOTIFICATIONS)
        before=java.io.ByteArrayOutputStream().also { DataFiles.backup(context,it) }.toByteArray()
        val prefs=AppSettings.preferences(context);locked=prefs.getBoolean("app_lock",false)
        prefs.edit().putBoolean("app_lock",false).putBoolean("setup_pending",false).putBoolean("professor_v2_seen",true).putString("language","en").commit()
    }
    @After fun restore() { DataFiles.restoreBytes(context,before);AppSettings.preferences(context).edit().putBoolean("app_lock",locked).commit() }
    private fun model(activity:MainActivity)=ViewModelProvider(activity,AppViewModelFactory.from(activity))[BudgetViewModel::class.java]

    @Test fun expenseDraftSurvivesActivityRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.addPurchase)).perform(click())
            onView(withId(R.id.etExpenseTitle)).perform(replaceText("Rotation draft"))
            onView(withId(R.id.etExpenseAmount)).perform(replaceText("12.34"),androidx.test.espresso.action.ViewActions.closeSoftKeyboard())
            scenario.recreate()
            onView(withId(R.id.etExpenseTitle)).check(matches(withText("Rotation draft")))
            onView(withId(R.id.etExpenseAmount)).check(matches(withText("12.34")))
            onView(withText(R.string.btn_cancel)).inRoot(isDialog()).perform(click())
            scenario.onActivity { assertNull(model(it).drafts.key) }
        }
    }
    @Test fun exportFromAnalyticsUsesSelectedMonthAndImmutableFile() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.nav_charts)).perform(click())
            onView(withId(R.id.previousMonth)).perform(click())
            val month=YearMonth.now().minusMonths(1)
            val more=AppSettings.localized(context).getString(androidx.appcompat.R.string.abc_action_menu_overflow_description)
            onView(withContentDescription(more)).perform(click())
            onView(withText(R.string.files_menu)).inRoot(isPlatformPopup()).perform(click())
            onView(withText(R.string.btn_continue)).inRoot(isDialog()).perform(click())
            onView(withText(R.string.export_csv)).inRoot(isDialog()).perform(click())
            var path:String?=null
            for(i in 0..399) {
                scenario.onActivity { path=model(it).pendingExport }
                if(path!=null) break
                Thread.sleep(25)
            }
            assertNotNull("Export snapshot prepared",path)
            onView(withText(containsString("Period: $month"))).inRoot(isDialog()).check(matches(isDisplayed()))
            val file=java.io.File(path!!);val original=file.readText()
            assertTrue(original.startsWith("\uFEFF"))
            val lines=original.lines().drop(1).filter { it.isNotBlank() }
            assertTrue(lines.all { it.startsWith("\"$month-") })
            scenario.onActivity { model(it).selectedMonth.value=month.minusMonths(1) }
            assertEquals(original,file.readText())
            scenario.recreate()
            onView(withContentDescription(more)).perform(click())
            onView(withText(R.string.files_menu)).inRoot(isPlatformPopup()).perform(click())
            onView(withText(R.string.btn_continue)).inRoot(isDialog()).perform(click())
            onView(withText(R.string.export_csv)).inRoot(isDialog()).perform(click())
            onView(withText(containsString("Period: $month"))).inRoot(isDialog()).check(matches(isDisplayed()))
            assertEquals(original,file.readText())
            onView(withText(R.string.btn_cancel)).inRoot(isDialog()).perform(click())
            assertFalse(file.exists())
        }
    }
    @Test fun emulatorCredentialUnlocksAndBackgroundRequiresAuthenticationAgain() {
        Assume.assumeTrue(android.os.Build.MODEL.contains("sdk_gphone"))
        val manager=context.getSystemService(android.app.KeyguardManager::class.java)
        Assume.assumeFalse(manager.isDeviceSecure)
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String): String=android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText() }
        fun waitPackage(packageName: String): Boolean {
            for(i in 0..399) {
                if(automation.rootInActiveWindow?.packageName?.toString()==packageName) return true
                Thread.sleep(25)
            }
            return false
        }
        fun findEditor(node: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
            if(node==null) return null
            if(node.isEditable && node.isEnabled) return node
            for(i in 0 until node.childCount) findEditor(node.getChild(i))?.let { return it }
            return null
        }
        fun waitCredentialEditor(): android.view.accessibility.AccessibilityNodeInfo? {
            for(i in 0..399) {
                val root=automation.rootInActiveWindow
                if(root?.packageName?.toString() in setOf("com.android.settings","com.android.systemui")) findEditor(root)?.let { return it }
                Thread.sleep(25)
            }
            return null
        }
        val disabledBefore=shell("locksettings get-disabled").trim()
        try {
            shell("locksettings set-disabled false")
            val result=shell("locksettings set-pin 2580")
            for(i in 0..199) { if(manager.isDeviceSecure) break;Thread.sleep(50) }
            assertTrue(result,manager.isDeviceSecure)
            AppSettings.preferences(context).edit().putBoolean("app_lock",true).commit()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val editor=waitCredentialEditor()
                assertNotNull("System credential input",editor)
                editor!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS)
                shell("input text 2580");shell("input keyevent 66")
                assertTrue("Application unlocked",waitPackage(context.packageName))
                scenario.onActivity { assertTrue(it.findViewById<android.view.View>(R.id.fragmentContainer).isShown) }
                var privateDialog: androidx.appcompat.app.AlertDialog?=null
                scenario.onActivity { activity -> privateDialog=BudgetDialogBuilder(activity).setMessage("Private finance draft").setPositiveButton(android.R.string.ok,null).create().also { it.show() } }
                automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
                for(i in 0..399) { if(scenario.state==androidx.lifecycle.Lifecycle.State.CREATED) break;Thread.sleep(25) }
                assertEquals("Application stopped after Home",androidx.lifecycle.Lifecycle.State.CREATED,scenario.state)
                shell("am start -W -n pl.edu.finanseosobiste/.ui.MainActivity -f 0x10200000")
                assertNotNull("Returning from background requires credential",waitCredentialEditor())
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    assertEquals(android.view.View.INVISIBLE,privateDialog!!.window!!.decorView.visibility)
                    assertTrue(privateDialog!!.window!!.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
                }
                for(attempt in 0..2) {
                    if(scenario.state==androidx.lifecycle.Lifecycle.State.DESTROYED) break
                    automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    for(i in 0..99) { if(scenario.state==androidx.lifecycle.Lifecycle.State.DESTROYED) break;Thread.sleep(25) }
                }
                assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED,scenario.state)
            }
        } finally {
            shell("locksettings clear --old 2580")
            if(disabledBefore=="true") shell("locksettings set-disabled true")
            AppSettings.preferences(context).edit().putBoolean("app_lock",false).commit()
        }
    }

}
