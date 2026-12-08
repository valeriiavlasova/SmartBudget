package pl.edu.finanseosobiste.ui

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.data.CategoryEntity
import pl.edu.finanseosobiste.databinding.ActivityMainBinding
import pl.edu.finanseosobiste.databinding.DialogAddExpenseBinding
import pl.edu.finanseosobiste.util.BudgetLimitCalculator

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: BudgetViewModel by viewModels { AppViewModelFactory.from(this) }
    private var cachedAccounts: List<pl.edu.finanseosobiste.data.Account> = emptyList()
    private var cachedCategories: List<CategoryEntity> = emptyList()

    private var migrationNoticeNeeded=false
    private val protectedActions=mutableListOf<()->Unit>()
    private var authenticated=false
    private var authenticationPending=false
    private var enablingLock=false
    private val unlock=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        authenticationPending=false
        if(result.resultCode==RESULT_OK) {
            if(enablingLock) AppSettings.preferences(this).edit().putBoolean("app_lock",true).apply()
            authenticated=true
            binding.root.visibility=android.view.View.VISIBLE
            val pending=protectedActions.toList();protectedActions.clear();pending.forEach { it() }
        } else if(!enablingLock) { protectedActions.clear();finish() }
        else binding.root.visibility=android.view.View.VISIBLE
        enablingLock=false
        configurePrivacy()
        if(authenticated) showMigrationNoticeIfNeeded()
    }
    private fun showMigrationNoticeIfNeeded() {
        if(!migrationNoticeNeeded || (AppSettings.preferences(this).getBoolean("app_lock",false) && !authenticated)) return
        migrationNoticeNeeded=false
        AppSettings.preferences(this).edit().putBoolean("professor_v2_seen",true).apply()
        BudgetDialogBuilder(this).setTitle(R.string.migration_notice_title).setMessage(R.string.migration_notice).setPositiveButton(android.R.string.ok,null).show()
    }
    private fun whenUnlocked(action: ()->Unit) {
        if(AppSettings.preferences(this).getBoolean("app_lock",false) && !authenticated) {
            protectedActions.add(action)
            if(::binding.isInitialized) authenticate(false)
        } else action()
    }
    private val protectedDialogs=mutableListOf<java.lang.ref.WeakReference<android.app.Dialog>>()
    internal fun registerProtectedDialog(dialog: android.app.Dialog) {
        protectedDialogs.removeAll { it.get()==null }
        protectedDialogs.add(java.lang.ref.WeakReference(dialog))
        val locked=AppSettings.preferences(this).getBoolean("app_lock",false)
        updateProtectedDialogs((!locked || authenticated) && !authenticationPending)
    }
    private fun updateProtectedDialogs(visible: Boolean) {
        val secure=AppSettings.preferences(this).getBoolean("app_lock",false) || authenticationPending
        protectedDialogs.forEach { reference -> reference.get()?.window?.let { dialogWindow ->
            if(secure) dialogWindow.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            else dialogWindow.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            dialogWindow.decorView.visibility=if(visible) android.view.View.VISIBLE else android.view.View.INVISIBLE
        } }
    }
    override fun onDestroy() {
        protectedDialogs.toList().forEach { it.get()?.dismiss() };protectedDialogs.clear()
        super.onDestroy()
    }
    private fun configurePrivacy() {
        if(AppSettings.preferences(this).getBoolean("app_lock",false)) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        val locked=AppSettings.preferences(this).getBoolean("app_lock",false)
        updateProtectedDialogs((!locked || authenticated) && !authenticationPending)
    }
    private fun authenticate(enabling: Boolean) {
        if(authenticationPending || isFinishing || isDestroyed) return
        val manager=getSystemService(android.app.KeyguardManager::class.java)
        if(!manager.isDeviceSecure) {
            Toast.makeText(this,R.string.secure_device_required,Toast.LENGTH_LONG).show()
            if(!enabling) { binding.root.visibility=android.view.View.INVISIBLE;finish() }
            return
        }
        @Suppress("DEPRECATION")
        val intent=manager.createConfirmDeviceCredentialIntent(getString(R.string.app_lock),getString(R.string.lock_prompt)) ?: return
        enablingLock=enabling;authenticationPending=true
        binding.root.visibility=android.view.View.INVISIBLE
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        updateProtectedDialogs(false)
        unlock.launch(intent)
    }
    private fun showAppLockSettings() {
        val enabled=AppSettings.preferences(this).getBoolean("app_lock",false)
        BudgetDialogBuilder(this).setTitle(R.string.app_lock).setMessage(R.string.app_lock_help)
            .setPositiveButton(if(enabled) R.string.disable_lock else R.string.enable_lock) { _,_ ->
                if(enabled) { AppSettings.preferences(this).edit().putBoolean("app_lock",false).apply();configurePrivacy() }
                else authenticate(true)
            }.setNegativeButton(R.string.btn_cancel,null).show()
    }
    private val dateHandler=android.os.Handler(android.os.Looper.getMainLooper())
    private val dateRefresh=object : Runnable {
        override fun run() { viewModel.refreshDate();dateHandler.postDelayed(this,60_000) }
    }
    override fun onStart() {
        super.onStart()
        if(isFinishing || isDestroyed) return
        viewModel.refreshDate()
        dateHandler.removeCallbacks(dateRefresh);dateHandler.postDelayed(dateRefresh,60_000)
        configurePrivacy()
        if(AppSettings.preferences(this).getBoolean("app_lock",false) && !authenticated) {
            binding.root.visibility=android.view.View.INVISIBLE
            authenticate(false)
        }
    }
    override fun onStop() {
        dateHandler.removeCallbacks(dateRefresh)
        if(AppSettings.preferences(this).getBoolean("app_lock",false) && !isChangingConfigurations && !authenticationPending) {
            authenticated=false;binding.root.visibility=android.view.View.INVISIBLE;updateProtectedDialogs(false)
        }
        super.onStop()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("auth_pending",authenticationPending);outState.putBoolean("auth_enabling",enablingLock)
        super.onSaveInstanceState(outState)
    }
    private val csvFile=registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> if(uri!=null) whenUnlocked { writeFile(uri,"csv") } else clearExport() }
    private val pdfFile=registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> if(uri!=null) whenUnlocked { writeFile(uri,"pdf") } else clearExport() }
    private val backupFile=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if(uri!=null) whenUnlocked { writeFile(uri,"backup") } }
    private val restoreFile=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) whenUnlocked { lifecycleScope.launch {
            try {
                val bytes=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { pl.edu.finanseosobiste.util.DataFiles.readBackup(this@MainActivity,uri) }
                val json=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { org.json.JSONObject(String(bytes,Charsets.UTF_8)) }
                require(json.getString("format")=="SmartBudget" && json.getInt("version") in 1..3)
                val count=listOf("accounts","expenses","cash_entries","savings_goals","recurring_payments").sumOf { json.optJSONArray(it)?.length() ?: 0 }
                val created=try { java.time.Instant.parse(json.getString("createdAt")).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM).withLocale(resources.configuration.locales[0])) } catch(_:Exception) { getString(R.string.unknown_date) }
                whenUnlocked {
                    BudgetDialogBuilder(this@MainActivity).setTitle(R.string.backup_restore)
                        .setMessage(getString(R.string.restore_preview,json.getInt("version"),created,count,getString(R.string.restore_warning)))
                        .setPositiveButton(R.string.backup_restore) { _,_ -> lifecycleScope.launch {
                            try {
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { pl.edu.finanseosobiste.util.DataFiles.restoreBytes(this@MainActivity,bytes) }
                                clearExport()
                                Toast.makeText(this@MainActivity,R.string.saved_success,Toast.LENGTH_LONG).show();recreate()
                            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
                            catch(_:Exception) { Toast.makeText(this@MainActivity,R.string.file_error,Toast.LENGTH_LONG).show() }
                        } }.setNegativeButton(R.string.btn_cancel,null).show()
                }
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(_:Exception) { Toast.makeText(this@MainActivity,R.string.file_error,Toast.LENGTH_LONG).show() }
        } }
    }
    private var writingExport=false
    private fun writeFile(uri: android.net.Uri, type: String) {
        writingExport=true
        lifecycleScope.launch {
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    contentResolver.openOutputStream(uri,"wt")!!.use { output ->
                        if(type=="backup") pl.edu.finanseosobiste.util.DataFiles.backup(this@MainActivity,output)
                        else {
                            val path=viewModel.pendingExport ?: error("Missing export snapshot")
                            java.io.File(path).inputStream().use { it.copyTo(output) }
                        }
                    }
                }
                if(type!="backup") clearExport()
                Toast.makeText(this@MainActivity,R.string.file_done,Toast.LENGTH_LONG).show()
            } catch(e: kotlinx.coroutines.CancellationException) { throw e }
            catch(_: Exception) { if(type!="backup") clearExport();Toast.makeText(this@MainActivity,R.string.file_error,Toast.LENGTH_LONG).show() }
            finally { writingExport=false }
        }
    }

    private fun clearExport() {
        viewModel.pendingExport?.let { java.io.File(it).delete() }
        viewModel.pendingExport=null;viewModel.pendingExportType=null;viewModel.pendingExportMonth=null;viewModel.pendingExportCount=0
    }
    private var preparingExport=false
    private var exportConfirmationShowing=false
    private fun confirmPreparedExport() {
        if(exportConfirmationShowing || writingExport) return
        val type=viewModel.pendingExportType ?: run { clearExport();return }
        val month=viewModel.pendingExportMonth ?: run { clearExport();return }
        val count=viewModel.pendingExportCount
        whenUnlocked {
            if(!exportConfirmationShowing) {
                exportConfirmationShowing=true
                BudgetDialogBuilder(this).setTitle(if(type=="csv") R.string.export_csv else R.string.export_pdf)
                    .setMessage(getString(R.string.export_snapshot,month,count))
                    .setPositiveButton(R.string.btn_continue) { _,_ -> if(type=="csv") csvFile.launch("SmartBudget-$month.csv") else pdfFile.launch("SmartBudget-$month.pdf") }
                    .setNegativeButton(R.string.btn_cancel) { _,_ -> clearExport() }.setOnCancelListener { clearExport() }
                    .create().also { dialog -> dialog.setOnDismissListener { exportConfirmationShowing=false };dialog.show() }
            }
        }
    }
    private fun prepareExport(type: String) {
        if(preparingExport || writingExport) return
        viewModel.pendingExport?.let { path ->
            if(java.io.File(path).exists()) { confirmPreparedExport();return }
            clearExport()
        }
        preparingExport=true
        lifecycleScope.launch {
            var file: java.io.File?=null
            try {
                val (month,raw)=viewModel.exportSnapshot { AppSettings.category(this@MainActivity,it) }
                val rows=raw.map { it.copy(categoryName=AppSettings.category(this@MainActivity,it.categoryName)) }
                val currency=BudgetLimitCalculator.currencyCode
                val headers=listOf(getString(R.string.csv_date),getString(R.string.hint_expense_title),getString(R.string.label_select_category),getString(R.string.hint_expense_amount),getString(R.string.currency_symbol),getString(R.string.hint_expense_note))
                val heading=getString(R.string.pdf_heading)
                val summary=getString(R.string.pdf_summary,rows.size,BudgetLimitCalculator.formatCurrency(rows.sumOf { it.amount }))
                file=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    java.io.File.createTempFile("export-", ".$type",cacheDir).also { target -> target.outputStream().use { output ->
                        if(type=="csv") pl.edu.finanseosobiste.util.DataFiles.csv(rows,currency,output,headers)
                        else pl.edu.finanseosobiste.util.DataFiles.pdf(rows,currency,output,heading,summary)
                    } }
                }
                viewModel.pendingExport=file!!.absolutePath
                viewModel.pendingExportType=type;viewModel.pendingExportMonth=month.toString();viewModel.pendingExportCount=rows.size
                confirmPreparedExport()
            } catch(e: kotlinx.coroutines.CancellationException) { file?.delete();clearExport();throw e }
            catch(_: Exception) { file?.delete();clearExport();Toast.makeText(this@MainActivity,R.string.file_error,Toast.LENGTH_LONG).show() }
            finally { preparingExport=false }
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppSettings.localized(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(if (AppSettings.preferences(this).getBoolean("dark", false)) androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES else androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO)
        setTheme(AppSettings.theme(this))
        AppSettings.configureMoney(this)
        configurePrivacy()
        migrationNoticeNeeded=getDatabasePath("finanse_osobiste_db").exists() && !AppSettings.preferences(this).getBoolean("professor_v2_seen",false)
        super.onCreate(savedInstanceState)
        authenticationPending=savedInstanceState?.getBoolean("auth_pending") ?: false
        enablingLock=savedInstanceState?.getBoolean("auth_enabling") ?: false
        binding = ActivityMainBinding.inflate(layoutInflater)
        if(AppSettings.preferences(this).getBoolean("app_lock",false) || authenticationPending) binding.root.visibility=android.view.View.INVISIBLE
        setContentView(binding.root)
        androidx.core.view.WindowCompat.getInsetsController(window,binding.root).isAppearanceLightNavigationBars = resources.getBoolean(R.bool.light_system_bars)
        binding.topAppBar.subtitle = null
        for (i in 0 until binding.topAppBar.childCount) {
            (binding.topAppBar.getChildAt(i) as? android.widget.TextView)?.apply {
                textSize=18f; typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD)
                setPadding(10,0,0,0)
            }
        }
        binding.topAppBar.overflowIcon = ContextCompat.getDrawable(this, R.drawable.ic_mint_bell)
        binding.bottomNavigation.isItemActiveIndicatorEnabled = false
        binding.topAppBar.menu.add(R.string.notification_settings).setOnMenuItemClickListener { showNotificationSettings(); true }
        binding.topAppBar.setSubtitleTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        binding.fabAddExpense.hide()

        viewModel.accounts.observe(this) { cachedAccounts=it;restoreExpenseDraft() }
        binding.topAppBar.menu.add(R.string.finance_title).setOnMenuItemClickListener { replaceFragment(FinanceFragment()); true }
        binding.topAppBar.menu.add(R.string.files_menu).setOnMenuItemClickListener {
            BudgetDialogBuilder(this).setMessage(R.string.backup_notice).setPositiveButton(R.string.btn_continue) { _,_ ->
                BudgetDialogBuilder(this).setItems(arrayOf(getString(R.string.export_csv),getString(R.string.export_pdf),getString(R.string.backup_create),getString(R.string.backup_restore))) { _,which ->
                    when(which) {
                        0 -> prepareExport("csv")
                        1 -> prepareExport("pdf")
                        2 -> backupFile.launch("SmartBudget-backup-${java.time.LocalDate.now()}.json")
                        3 -> BudgetDialogBuilder(this).setMessage(R.string.restore_warning).setPositiveButton(R.string.backup_restore) { _,_ -> restoreFile.launch(arrayOf("application/json","text/plain","application/octet-stream")) }.setNegativeButton(R.string.btn_cancel,null).show()
                    }
                }.show()
            }.setNegativeButton(R.string.btn_cancel,null).show()
            true
        }
        binding.topAppBar.menu.add(R.string.settings).setOnMenuItemClickListener {
            BudgetDialogBuilder(this).setTitle(R.string.settings)
                .setItems(arrayOf(getString(R.string.language), getString(R.string.theme), getString(R.string.dark_mode), getString(R.string.future_budget), getString(R.string.currency_setting), getString(R.string.notification_settings),getString(R.string.app_lock),getString(R.string.data_reset))) { _, which ->
                    val prefs = AppSettings.preferences(this)
                    if (which == 7) {
                        BudgetDialogBuilder(this).setMessage(R.string.data_reset_warning).setPositiveButton(R.string.btn_continue) { _,_ -> showDataSetup(false) }.setNegativeButton(R.string.btn_cancel,null).show()
                    } else if (which == 6) {
                        showAppLockSettings()
                    } else if (which == 5) {
                        showNotificationSettings()
                    } else if (which == 4) {
                        val codes=AppSettings.currencies
                        val previous=prefs.getString("currency","PLN") ?: "PLN"
                        BudgetDialogBuilder(this).setTitle(R.string.currency_setting)
                            .setSingleChoiceItems(codes,codes.indexOf(previous)) { choice,index ->
                                choice.dismiss()
                                if(codes[index]!=previous) BudgetDialogBuilder(this).setTitle(R.string.currency_setting)
                                    .setMessage(getString(R.string.currency_change_confirm,previous,codes[index])+"\n\n"+getString(R.string.currency_note))
                                    .setPositiveButton(R.string.btn_save) { _,_ -> prefs.edit().putString("currency",codes[index]).apply();AppSettings.configureMoney(this);recreate() }
                                    .setNegativeButton(R.string.btn_cancel,null).show()
                            }.setNegativeButton(R.string.btn_cancel,null).show()
                    } else if (which == 2) {
                        prefs.edit().putBoolean("dark", !prefs.getBoolean("dark", false)).apply(); recreate()
                    } else if (which == 3) {
                        showFutureBudgetForm()
                    } else if (which == 0) {
                        val codes = arrayOf("en", "uk", "pl")
                        BudgetDialogBuilder(this).setTitle(R.string.language)
                            .setSingleChoiceItems(arrayOf("English", "Українська", "Polski"), codes.indexOf(prefs.getString("language", AppSettings.language(this)))) { d, i ->
                                prefs.edit().putString("language", codes[i]).apply()
                                d.dismiss(); recreate()
                            }.setNegativeButton(R.string.btn_cancel, null).show()
                    } else {
                        BudgetDialogBuilder(this).setTitle(R.string.theme)
                            .setSingleChoiceItems(arrayOf(getString(R.string.theme_blue), getString(R.string.theme_purple), getString(R.string.theme_coral), getString(R.string.theme_amber), getString(R.string.theme_rose), getString(R.string.theme_indigo), getString(R.string.theme_sky), getString(R.string.theme_teal), getString(R.string.theme_emerald), getString(R.string.theme_plum), getString(R.string.theme_cocoa), getString(R.string.theme_slate), getString(R.string.theme_crimson)), prefs.getInt("theme", 0)) { d, i ->
                                prefs.edit().putInt("theme", i).apply()
                                d.dismiss(); recreate()
                            }.setNegativeButton(R.string.btn_cancel, null).show()
                    }
                }.show()
            true
        }
        viewModel.plannerMessage.observe(this) { id ->
            if (id != null) {
                Toast.makeText(this, id, Toast.LENGTH_SHORT).show()
                viewModel.plannerMessage.value = null
            }
        }
        requestNotificationPermissionIfNeeded()

        viewModel.allCategories.observe(this) { categories ->
            cachedCategories = categories
            restoreExpenseDraft()
        }

        if (savedInstanceState == null) {
            replaceFragment(DashboardFragment())
        }

        if (savedInstanceState != null && supportFragmentManager.findFragmentById(R.id.fragmentContainer) !is DashboardFragment) binding.fabAddExpense.hide()
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> {
                    binding.fabAddExpense.hide()
                    replaceFragment(DashboardFragment())
                    true
                }
                R.id.nav_charts -> {
                    binding.fabAddExpense.hide(); replaceFragment(ChartsFragment())
                    true
                }
                R.id.nav_limits -> {
                    binding.fabAddExpense.hide(); replaceFragment(LimitsFragment())
                    true
                }
                R.id.nav_planner -> { binding.fabAddExpense.hide(); replaceFragment(PlannerFragment()); true }
                else -> false
            }
        }

        showMigrationNoticeIfNeeded()
        if(AppSettings.preferences(this).getBoolean("setup_pending",false)) whenUnlocked { showDataSetup(true) }
        binding.fabAddExpense.setOnClickListener {
            showAddExpenseDialog()
        }
    }

    private fun replaceFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }

    fun showAddExpenseDialog(existing: pl.edu.finanseosobiste.data.ExpenseWithCategory? = null) {
        if (cachedCategories.isEmpty()) {
            Toast.makeText(
                this,
                getString(R.string.loading_categories),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val draftKey="expense"
        if(existing!=null) viewModel.drafts.put(draftKey,"existing",existing)
        val draft=viewModel.drafts.read(draftKey)
        val dialogBinding = DialogAddExpenseBinding.inflate(layoutInflater)
        val accounts=cachedAccounts.toList()
        if(accounts.isEmpty()) { Toast.makeText(this,R.string.loading_categories,Toast.LENGTH_SHORT).show();return }
        dialogBinding.expenseAccount.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,accounts.map { AppSettings.account(this,it.name) })
        dialogBinding.expenseAccount.setSelection(accounts.indexOfFirst { it.id==(existing?.accountId ?: 1L) }.coerceAtLeast(0))
        val selectedDate = java.util.Calendar.getInstance()
        if (existing != null) selectedDate.timeInMillis = existing.timestamp
        (draft.getSerializable("date") as? Long)?.let { selectedDate.timeInMillis=it }
        fun updateDateLabel() {
            dialogBinding.btnPurchaseDate.text = getString(R.string.purchase_date,
                java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, resources.configuration.locales[0]).format(selectedDate.time))
        }
        updateDateLabel()
        dialogBinding.btnPurchaseDate.setOnClickListener {
            android.app.DatePickerDialog(this, { _, year, month, day ->
                selectedDate.set(year, month, day, 12, 0, 0)
                selectedDate.set(java.util.Calendar.MILLISECOND, 0)
                viewModel.drafts.put(draftKey,"date",selectedDate.timeInMillis)
                updateDateLabel()
            }, selectedDate.get(java.util.Calendar.YEAR), selectedDate.get(java.util.Calendar.MONTH), selectedDate.get(java.util.Calendar.DAY_OF_MONTH)).apply {
                datePicker.maxDate = System.currentTimeMillis()
            }.show()
        }
        val categoryNames = cachedCategories.map { AppSettings.category(this, it.name) }
        val spinnerAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            categoryNames
        )
        dialogBinding.spinnerCategory.adapter = spinnerAdapter
        if (existing != null) {
            dialogBinding.etExpenseTitle.setText(existing.title)
            dialogBinding.etExpenseAmount.setText(pl.edu.finanseosobiste.util.Money.input(existing.amount))
            dialogBinding.etExpenseNote.setText(existing.note)
            dialogBinding.spinnerCategory.setSelection(cachedCategories.indexOfFirst { it.id == existing.categoryId }.coerceAtLeast(0))
        }

        val dialog = BudgetDialogBuilder(this)
            .setTitle(if (existing == null) R.string.dialog_add_expense_title else R.string.edit_purchase)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.btn_save, null)
            .setNegativeButton(R.string.btn_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = dialogBinding.etExpenseTitle.text?.toString().orEmpty()
                val amountText = dialogBinding.etExpenseAmount.text?.toString().orEmpty()
                val note = dialogBinding.etExpenseNote.text?.toString().orEmpty()
                val selectedPosition = dialogBinding.spinnerCategory.selectedItemPosition

                val validAmount = if(title.isBlank()) null else try { pl.edu.finanseosobiste.util.Money.parse(amountText) } catch(_:Exception) { null }
                if (validAmount == null || selectedPosition !in cachedCategories.indices) {
                    Toast.makeText(
                        this,
                        getString(R.string.error_invalid_input),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    selectedDate.timeInMillis = minOf(selectedDate.timeInMillis,System.currentTimeMillis())
                    val selectedCategory = cachedCategories[selectedPosition]
                    val result=if (existing != null) viewModel.editExpense(pl.edu.finanseosobiste.data.ExpenseEntity(existing.id, title.trim(), validAmount, selectedCategory.id, selectedDate.timeInMillis, note.trim(), accounts[dialogBinding.expenseAccount.selectedItemPosition].id))
                    else viewModel.addExpense(
                        title = title,
                        amount = validAmount,
                        categoryId = selectedCategory.id,
                        note = note,
                        timestamp = selectedDate.timeInMillis,
                        accountId = accounts[dialogBinding.expenseAccount.selectedItemPosition].id
                    )
                    dialog.saveWhenConfirmed(this,result)
                }
            }
        }
        viewModel.drafts.attach(draftKey,dialog,dialogBinding.root,this)
        dialog.show()
    }
    @Suppress("DEPRECATION")
    private fun restoreExpenseDraft() {
        if(viewModel.drafts.key=="future_budget" && !viewModel.drafts.showing) whenUnlocked { if(!viewModel.drafts.showing) showFutureBudgetForm() }

        if(viewModel.drafts.key=="expense" && !viewModel.drafts.showing && cachedAccounts.isNotEmpty() && cachedCategories.isNotEmpty()) whenUnlocked {
            if(!viewModel.drafts.showing) showAddExpenseDialog(viewModel.drafts.read("expense").getSerializable("existing") as? pl.edu.finanseosobiste.data.ExpenseWithCategory)
        }
    }

    private fun showFutureBudgetForm() {
                        val input = android.widget.EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL; hint = getString(R.string.hint_monthly_limit) }
                        val dialog = BudgetDialogBuilder(this).setTitle(R.string.future_budget).setMessage(R.string.future_help).setView(input).setPositiveButton(R.string.btn_save, null).setNegativeButton(R.string.btn_cancel, null).create()
                        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                            val value = pl.edu.finanseosobiste.util.Money.parseOrNull(input.text.toString())
                            if (value == null || value <= 0) input.error = getString(R.string.invalid_limit)
                            else dialog.saveWhenConfirmed(this,viewModel.setFutureBudget(value))
                        } };viewModel.drafts.attach("future_budget",dialog,input,this);dialog.show()
    }

    private var setupShowing=false
    private fun showDataSetup(first: Boolean) {
        if(setupShowing) return
        setupShowing=true
        fun choose(demo: Boolean) {
            lifecycleScope.launch {
                try {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { (application as pl.edu.finanseosobiste.FinanseApplication).repository.resetData(demo) }
                    AppSettings.preferences(this@MainActivity).edit().putBoolean("setup_pending",false).putBoolean("demonstration",demo).apply()
                    getSharedPreferences("budget_alert_history",MODE_PRIVATE).edit().clear().apply()
                    clearExport();viewModel.resetPresentation();recreate()
                } catch(e:kotlinx.coroutines.CancellationException) { throw e }
                catch(_:Exception) { setupShowing=false;Toast.makeText(this@MainActivity,R.string.save_error,Toast.LENGTH_LONG).show();if(first) showDataSetup(true) }
            }
        }
        val dialog=BudgetDialogBuilder(this).setTitle(R.string.setup_title).setMessage(R.string.setup_help)
            .setPositiveButton(R.string.setup_empty) { _,_ -> choose(false) }
            .setNeutralButton(R.string.setup_demo) { _,_ -> choose(true) }.setCancelable(!first)
        if(!first) dialog.setNegativeButton(R.string.btn_cancel) { _,_ -> setupShowing=false }
        dialog.setOnCancelListener { setupShowing=false }.show()
    }

    private fun showNotificationSettings() {
        val prefs=AppSettings.preferences(this)
        val checked=booleanArrayOf(prefs.getBoolean("notify_limits",true))
        BudgetDialogBuilder(this).setTitle(R.string.notification_settings).setMessage(R.string.notification_help)
            .setPositiveButton(R.string.btn_continue) { _,_ ->
                BudgetDialogBuilder(this).setTitle(R.string.notification_settings)
                    .setMultiChoiceItems(arrayOf(getString(R.string.notify_limits)),checked) { _,_,enabled -> checked[0]=enabled }
                    .setPositiveButton(R.string.btn_save) { _,_ -> prefs.edit().putBoolean("notify_limits",checked[0]).apply();if(checked[0]) requestNotificationPermissionIfNeeded() }
                    .setNegativeButton(R.string.btn_cancel,null)
                    .setNeutralButton(R.string.notification_system_settings) { _,_ -> startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,packageName)) }.show()
            }.setNegativeButton(R.string.btn_cancel,null).show()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if(!AppSettings.preferences(this).getBoolean("notify_limits",true)) return
        if(AppSettings.preferences(this).getBoolean("app_lock",false) && !authenticated) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

