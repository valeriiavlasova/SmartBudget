package pl.edu.finanseosobiste.ui

import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.fragment.app.activityViewModels
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.data.*
import pl.edu.finanseosobiste.util.Money

class FinanceFragment:Fragment() {
    private val shared: BudgetViewModel by activityViewModels { AppViewModelFactory.from(requireContext()) }
    private val model:FinanceViewModel by viewModels { AppViewModelFactory.from(requireContext()) }
    private var content:LinearLayout?=null
    private var historyQuery=""
    private var visibleEntries=100
    override fun onCreate(state: Bundle?) { super.onCreate(state);historyQuery=state?.getString("ledger_query") ?: "";visibleEntries=state?.getInt("ledger_count",100) ?: 100 }
    override fun onSaveInstanceState(out: Bundle) { out.putString("ledger_query",historyQuery);out.putInt("ledger_count",visibleEntries);super.onSaveInstanceState(out) }
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun column()=LinearLayout(requireContext()).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(12),dp(16),dp(12)) }
    private fun text(s:String,size:Float=14f)=TextView(requireContext()).apply { text=s;textSize=size;if(size>=18f) setTypeface(typeface,android.graphics.Typeface.BOLD);setTextColor(requireContext().getColor(R.color.text_primary));setPadding(0,dp(5),0,dp(5)) }
    private fun button(label:Int,run:()->Unit)=MaterialButton(requireContext()).apply { setText(label);setOnClickListener { run() } }
    override fun onCreateView(i:LayoutInflater,c:ViewGroup?,state:Bundle?):View = androidx.core.widget.NestedScrollView(requireContext()).apply { val layout=column();content=layout;addView(layout) }
    override fun onViewCreated(view:View,state:Bundle?) {
        model.onSaved={ shared.drafts.clear() }
        model.savingsGoals.observe(viewLifecycleOwner) { render() }
        model.accounts.observe(viewLifecycleOwner) { render() }
        model.balances.observe(viewLifecycleOwner) { render() };model.entries.observe(viewLifecycleOwner) { render() }
        model.message.observe(viewLifecycleOwner) { it?.let { Toast.makeText(requireContext(),it,Toast.LENGTH_LONG).show();model.message.value=null } }
    }
    private fun render() {
        val root=content ?: return;root.removeAllViews()
        root.addView(text(getString(R.string.finance_title),28f));root.addView(text(getString(R.string.finance_help)))
        root.addView(text(getString(R.string.balance_policy),12f))
        val balances=model.balances.value.orEmpty()
        root.addView(text(getString(R.string.finance_total)+": "+MintUi.money(balances.sumOf { it.balanceMinor }),24f))
        val reserves=model.savingsGoals.value.orEmpty().sumOf { it.saved }
        root.addView(text(getString(R.string.finance_reserves,MintUi.money(reserves))))
        root.addView(text(getString(R.string.finance_wealth,MintUi.money(Math.addExact(balances.sumOf { it.balanceMinor },reserves)))) )
        balances.forEach { row -> root.addView(MaterialCardView(requireContext()).apply {
            radius=dp(20).toFloat();setCardBackgroundColor(requireContext().getColor(R.color.surface_white))
            strokeWidth=0
            addView(column().apply { addView(text(AppSettings.account(requireContext(),row.name),18f));addView(text(MintUi.money(row.balanceMinor),24f));if(row.balanceMinor<0) addView(text(getString(R.string.finance_debt))) })
            setOnClickListener { model.accounts.value?.firstOrNull { it.id==row.id }?.let { accountForm(it) } }
        },LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(10) }) }
        root.addView(button(R.string.finance_new_account) { accountForm() })
        root.addView(button(R.string.finance_income) { entryForm(false) })
        root.addView(button(R.string.finance_transfer) { entryForm(true) })
        root.addView(text(getString(R.string.finance_history),20f))
        root.addView(text(getString(R.string.finance_edit_hint),12f))
        val allEntries=model.entries.value.orEmpty()
        fun accountName(entry: CashEntry): String {
            val source=AppSettings.account(requireContext(),balances.firstOrNull { it.id==entry.accountId }?.name.orEmpty())
            val destination=if(entry.kind=="TRANSFER") allEntries.firstOrNull { it.transferKey==entry.transferKey && it.amountMinor>0 }?.let { other -> AppSettings.account(requireContext(),balances.firstOrNull { it.id==other.accountId }?.name.orEmpty()) } else null
            return if(destination!=null) "$source → $destination" else source
        }
        val matching=allEntries.filter { it.kind!="TRANSFER" || it.amountMinor<0 }.filter {
            val date=java.time.Instant.ofEpochMilli(it.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
            historyQuery.isBlank() || listOf(it.title,accountName(it),date).any { value -> value.contains(historyQuery,ignoreCase=true) }
        }
        val entries=matching.take(visibleEntries)
        root.addView(MaterialButton(requireContext()).apply { text=getString(R.string.ledger_search)+(if(historyQuery.isBlank()) "" else ": $historyQuery");setOnClickListener {
            val input=EditText(requireContext()).apply { setText(historyQuery) }
            BudgetDialogBuilder(requireContext()).setTitle(R.string.ledger_search).setView(input).setPositiveButton(R.string.btn_save) { _,_ -> historyQuery=input.text.toString().trim();visibleEntries=100;render() }.setNeutralButton(R.string.clear_filters) { _,_ -> historyQuery="";visibleEntries=100;render() }.setNegativeButton(R.string.btn_cancel,null).show()
        } })
        if(entries.isEmpty()) root.addView(text(getString(R.string.finance_empty)))
        entries.forEach { entry ->
            val account=accountName(entry)
            val date=java.time.Instant.ofEpochMilli(entry.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(resources.configuration.locales[0]))
            val kind=getString(when(entry.kind) { "INCOME" -> R.string.finance_income; "SAVING" -> if(entry.amountMinor<0) R.string.contribute else R.string.withdraw_savings; else -> R.string.finance_transfer })
            root.addView(text("$kind · ${entry.title}\n$account · $date · ${MintUi.money(kotlin.math.abs(entry.amountMinor))}").apply {
                if(entry.kind!="SAVING") setOnClickListener { entryForm(entry.kind=="TRANSFER",entry) }
                setOnLongClickListener { if(entry.kind=="SAVING") { Toast.makeText(requireContext(),R.string.savings_history_help,Toast.LENGTH_LONG).show();return@setOnLongClickListener true }; BudgetDialogBuilder(requireContext()).setMessage(R.string.finance_remove)
                    .setPositiveButton(R.string.btn_delete) { _,_->model.remove(entry) }.setNegativeButton(R.string.btn_cancel,null).show();true }
            })
        }
        if(entries.size<matching.size) root.addView(button(R.string.load_more) { visibleEntries+=100;render() })
        restoreFinanceDraft()
    }
    private fun restoreFinanceDraft() {
        if(shared.drafts.showing || model.accounts.value==null || model.entries.value==null) return
        val key=shared.drafts.key ?: return
        val id=key.substringAfter(":","0").toLongOrNull() ?: return
        when(key.substringBefore(":")) {
            "account" -> accountForm(model.accounts.value.orEmpty().firstOrNull { it.id==id })
            "income","transfer" -> entryForm(key.startsWith("transfer"),model.entries.value.orEmpty().firstOrNull { it.id==id })
        }
    }
    private fun field(layout:LinearLayout,label:Int,numeric:Boolean=false)=EditText(requireContext()).apply {
        hint=getString(label);inputType=if(numeric) android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL else android.text.InputType.TYPE_CLASS_TEXT
        layout.addView(this)
    }
    private fun form(title:Int,layout:LinearLayout,key:String,save:()->kotlinx.coroutines.Deferred<Boolean>) {
        val dialog=BudgetDialogBuilder(requireContext()).setTitle(title).setView(ScrollView(requireContext()).apply { addView(layout) }).setPositiveButton(R.string.btn_save,null).setNegativeButton(R.string.btn_cancel,null).create()
        dialog.setOnShowListener { dialog.getButton(-1).setOnClickListener {
            try { dialog.saveWhenConfirmed(viewLifecycleOwner,save()) } catch(_:Exception) { Toast.makeText(requireContext(),R.string.error_invalid_input,Toast.LENGTH_LONG).show() }
        } };shared.drafts.attach(key,dialog,layout,viewLifecycleOwner);dialog.show()
    }
    private fun accountForm(existing:Account?=null) {
        val layout=column();val name=field(layout,R.string.plan_name).apply { setText(existing?.name.orEmpty()) };val opening=field(layout,R.string.finance_opening,true).apply { setText(java.math.BigDecimal.valueOf(existing?.openingMinor ?: 0L,2).toPlainString()) }
        form(R.string.finance_new_account,layout,"account:${existing?.id ?: 0}") { require(name.text.isNotBlank());val amount=Money.parse(opening.text.toString(),true);if(existing==null) model.addAccount(name.text.toString(),amount) else model.editAccount(existing.copy(name=name.text.toString().trim(),openingMinor=amount)) }
    }
    private fun entryForm(transfer:Boolean,existing:CashEntry?=null) {
        val accounts=model.accounts.value.orEmpty().toList()
        if(accounts.size<(if(transfer) 2 else 1)) { Toast.makeText(requireContext(),R.string.finance_need_accounts,Toast.LENGTH_LONG).show();return }
        val layout=column()
        fun selector(label:Int):Spinner { layout.addView(text(getString(label)));return Spinner(requireContext()).apply {
            adapter=ArrayAdapter(requireContext(),android.R.layout.simple_spinner_dropdown_item,accounts.map { AppSettings.account(requireContext(),it.name) });layout.addView(this)
        } }
        val from=selector(if(transfer) R.string.finance_from else R.string.finance_account).apply { setSelection(accounts.indexOfFirst { it.id==existing?.accountId }.coerceAtLeast(0)) }
        val destination=existing?.let { record -> model.entries.value.orEmpty().firstOrNull { it.kind=="TRANSFER" && it.transferKey==record.transferKey && it.amountMinor>0 }?.accountId }
        val to=if(transfer) selector(R.string.finance_to).apply { setSelection(if(destination==null) 1 else accounts.indexOfFirst { it.id==destination }.coerceAtLeast(0)) } else null
        val title=field(layout,R.string.plan_name).apply { setText(existing?.title.orEmpty()) };val amount=field(layout,R.string.hint_expense_amount,true).apply { existing?.let { setText(Money.input(kotlin.math.abs(it.amountMinor))) } }
        val draftKey="${if(transfer) "transfer" else "income"}:${existing?.id ?: 0}"
        var date=existing?.let { java.time.Instant.ofEpochMilli(it.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalDate() } ?: java.time.LocalDate.now()
        (shared.drafts.read(draftKey).getSerializable("date") as? String)?.let { date=java.time.LocalDate.parse(it) }
        layout.addView(button(R.string.purchase_date) { android.app.DatePickerDialog(requireContext(),{ _,y,m,d->date=java.time.LocalDate.of(y,m+1,d) },date.year,date.monthValue-1,date.dayOfMonth).apply { datePicker.maxDate=System.currentTimeMillis() }.show() }.apply {
            text=date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(resources.configuration.locales[0]));setOnClickListener { android.app.DatePickerDialog(requireContext(),{ _,y,m,d->date=java.time.LocalDate.of(y,m+1,d);shared.drafts.put(draftKey,"date",date.toString());text=date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(resources.configuration.locales[0])) },date.year,date.monthValue-1,date.dayOfMonth).apply { datePicker.maxDate=System.currentTimeMillis() }.show() }
        })
        form(if(transfer) R.string.finance_transfer else R.string.finance_income,layout,draftKey) {
            require(title.text.isNotBlank());val minor=Money.parse(amount.text.toString());val time=date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            if(existing!=null) model.editEntry(existing.id,title.text.toString(),minor,accounts[from.selectedItemPosition].id,to?.let { accounts[it.selectedItemPosition].id },time)
            else if(transfer) { require(from.selectedItemPosition!=to!!.selectedItemPosition);model.transfer(accounts[from.selectedItemPosition].id,accounts[to.selectedItemPosition].id,minor,time,title.text.toString()) }
            else model.income(accounts[from.selectedItemPosition].id,title.text.toString(),minor,time)
        }
    }
    override fun onDestroyView() { content=null;super.onDestroyView() }
}
