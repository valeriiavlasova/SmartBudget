package pl.edu.finanseosobiste.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.databinding.DialogEditLimitBinding
import pl.edu.finanseosobiste.databinding.FragmentDashboardBinding
import pl.edu.finanseosobiste.util.BudgetLimitCalculator
import pl.edu.finanseosobiste.util.LimitStatus

class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!

    private val viewModel: BudgetViewModel by activityViewModels { AppViewModelFactory.from(requireContext()) }
    private lateinit var expenseAdapter: ExpenseAdapter

    private var monthRows: List<pl.edu.finanseosobiste.data.ExpenseWithCategory> = emptyList()
    private var showAllRows: Boolean get()=viewModel.showAllRows; set(value) { viewModel.showAllRows=value }
    private var categoryFilter: Long? get()=viewModel.categoryFilter; set(value) { viewModel.categoryFilter=value }
    private var minimum: Long get()=viewModel.minimum; set(value) { viewModel.minimum=value }
    private var maximum: Long get()=viewModel.maximum; set(value) { viewModel.maximum=value }
    private var baseLimit = 350000L
    private var monthLimit: Long? = null
    private var currentTotalSpent: Long = 0L
    private var currentGlobalLimit: Long = 350000L

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if(AppSettings.preferences(requireContext()).getBoolean("demonstration",false)) binding.tvMonthlySummaryTitle.setText(R.string.demo_badge)
        binding.addPurchase.setOnClickListener { (requireActivity() as MainActivity).showAddExpenseDialog() }

        binding.btnMonth.setOnClickListener { chooseMonth() }
        binding.previousMonth.setOnClickListener { viewModel.selectedMonth.value = viewModel.selectedMonth.value!!.minusMonths(1) }
        binding.nextMonth.setOnClickListener { viewModel.selectedMonth.value = viewModel.selectedMonth.value!!.plusMonths(1) }
        binding.cardMonthlySummary.setOnClickListener { if (viewModel.selectedMonth.value == java.time.YearMonth.now()) showEditGlobalBudgetDialog() }
        viewModel.selectedMonth.observe(viewLifecycleOwner) { month ->
            binding.btnEditGlobalBudget.isEnabled = month == java.time.YearMonth.now()
            binding.btnMonth.text = month.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", resources.configuration.locales[0]))
            binding.tvMonthlySummaryTitle.setText(if(AppSettings.preferences(requireContext()).getBoolean("demonstration",false)) R.string.demo_badge else R.string.global_budget)
        }
        setupRecyclerView()
        binding.searchPurchases.setText(viewModel.search)
        if(showAllRows) binding.filterPurchases.setText(R.string.filters)
        binding.searchPurchases.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { applyFilters() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        binding.filterPurchases.setOnClickListener {
            if(!showAllRows) { showAllRows=true; binding.filterPurchases.setText(R.string.filters); applyFilters() }
            else showFilters()
        }
        binding.searchPurchases.setOnLongClickListener { showFilters(); true }
        observeData()
        viewModel.allCategories.observe(viewLifecycleOwner) { restoreDashboardDraft() }

        binding.btnEditGlobalBudget.setOnClickListener {
            showEditGlobalBudgetDialog()
        }
    }

    private fun chooseMonth() {
        val current = viewModel.selectedMonth.value ?: java.time.YearMonth.now()
        val layout = android.widget.LinearLayout(requireContext()).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
        val year = android.widget.NumberPicker(requireContext()).apply { minValue = 2000; maxValue = 2100; value = current.year.coerceIn(2000,2100); wrapSelectorWheel = false }
        val month = android.widget.NumberPicker(requireContext()).apply {
            minValue=1; maxValue=12
            displayedValues=(1..12).map { java.time.Month.of(it).getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, resources.configuration.locales[0]) }.toTypedArray()
            value=current.monthValue
        }
        layout.orientation = android.widget.LinearLayout.HORIZONTAL
        layout.addView(year); layout.addView(month)
        val dialog = BudgetDialogBuilder(requireContext()).setTitle(R.string.choose_month).setView(layout)
            .setPositiveButton(R.string.btn_save, null).setNegativeButton(R.string.btn_cancel, null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val y = year.value
            
            viewModel.selectedMonth.value = java.time.YearMonth.of(y, month.value)
            dialog.dismiss()
        } }
        dialog.show()
    }

    private fun setupRecyclerView() {
        expenseAdapter = ExpenseAdapter(onEditClick = { (requireActivity() as MainActivity).showAddExpenseDialog(it) }) { expense ->
            viewModel.deleteWithUndo(expense) {
                if (_binding != null) com.google.android.material.snackbar.Snackbar.make(binding.root, getString(R.string.purchase_deleted, expense.title), com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                    .setAction(R.string.undo) { viewModel.restoreExpense(expense) }.show()
            }
        }
        binding.rvExpenses.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = expenseAdapter
        }
    }

    private fun applyFilters() {
        val query=binding.searchPurchases.text.toString().trim()
        viewModel.search=query
        val rows=viewModel.filter(monthRows) { AppSettings.category(requireContext(),it) }
        expenseAdapter.submitList(if(!showAllRows && query.isBlank() && categoryFilter==null && minimum==0L && maximum==Long.MAX_VALUE) rows.take(3) else rows)
        binding.tvEmptyExpenses.visibility=if(rows.isEmpty()) View.VISIBLE else View.GONE
        binding.tvRecentExpensesHeader.text=if(query.isBlank() && categoryFilter==null && minimum==0L && maximum==Long.MAX_VALUE) getString(R.string.recent_expenses_title) else getString(R.string.filtered_count,rows.size,MintUi.money(rows.sumOf { it.amount }))
    }
    private fun showFilters() {
        val categories=viewModel.allCategories.value.orEmpty()
        val layout=android.widget.LinearLayout(requireContext()).apply { orientation=android.widget.LinearLayout.VERTICAL; setPadding(32,16,32,16) }
        val category=android.widget.Spinner(requireContext()).apply {
            adapter=android.widget.ArrayAdapter(requireContext(),android.R.layout.simple_spinner_dropdown_item,listOf(getString(R.string.all_categories_filter))+categories.map { AppSettings.category(requireContext(),it.name) })
            setSelection(categories.indexOfFirst { it.id==categoryFilter }+1)
        }
        fun input(label: Int, value: Long)=android.widget.EditText(requireContext()).apply { hint=getString(label); inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL; if(value>0 && value<Long.MAX_VALUE) setText(pl.edu.finanseosobiste.util.Money.input(value)) }
        val min=input(R.string.minimum_amount,minimum);val max=input(R.string.maximum_amount,maximum)
        layout.addView(category);layout.addView(min);layout.addView(max)
        val dialog=BudgetDialogBuilder(requireContext()).setTitle(R.string.filters).setView(layout).setPositiveButton(R.string.btn_save,null).setNegativeButton(R.string.btn_cancel,null).setNeutralButton(R.string.clear_filters) { _,_ -> categoryFilter=null;minimum=0L;maximum=Long.MAX_VALUE;binding.searchPurchases.setText("");applyFilters();viewModel.drafts.clear() }.create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val lo=if(min.text.isBlank()) 0L else pl.edu.finanseosobiste.util.Money.parseOrNull(min.text.toString(),true)
            val hi=if(max.text.isBlank()) Long.MAX_VALUE else pl.edu.finanseosobiste.util.Money.parseOrNull(max.text.toString(),true)
            if(lo==null || hi==null || lo<0 || hi<lo) { min.error=getString(R.string.error_invalid_input);return@setOnClickListener }
            minimum=lo;maximum=hi;categoryFilter=categories.getOrNull(category.selectedItemPosition-1)?.id;applyFilters();viewModel.drafts.clear();dialog.dismiss()
        } };viewModel.drafts.attach("filters",dialog,layout,viewLifecycleOwner);dialog.show()
    }

    private fun observeData() {
        viewModel.history.observe(viewLifecycleOwner) { expenses ->
            monthRows=expenses
            applyFilters()
            currentTotalSpent = expenses.sumOf { it.amount }
            updateSummaryCard()
        }

        viewModel.effectiveBudget.observe(viewLifecycleOwner) { limit ->
            monthLimit = limit; currentGlobalLimit = limit ?: baseLimit; updateSummaryCard()
        }
        viewModel.budgetConfig.observe(viewLifecycleOwner) { config ->
            if (config != null) {
                baseLimit = config.totalMonthlyLimit
                currentGlobalLimit = monthLimit ?: baseLimit
                updateSummaryCard()
            }
        }
    }

    private fun updateSummaryCard() {
        val eval = BudgetLimitCalculator.evaluateLimit(
            spent = currentTotalSpent,
            limit = currentGlobalLimit
        )

        binding.tvTotalSpentAmount.text = MintUi.amountPair(requireContext(), currentTotalSpent, currentGlobalLimit, 24, 15)
        binding.remainingAmount.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_mint_goal,0,0,0)
        binding.remainingAmount.compoundDrawablePadding = (4*resources.displayMetrics.density).toInt()
        binding.remainingAmount.text = MintUi.money(eval.remaining) + "\n" + getString(R.string.mint_remaining)
        binding.progressTotalBudget.progress = eval.percentage.coerceIn(0, 100)
        binding.progressTotalBudget.setIndicatorColor(when(eval.status) {
            LimitStatus.SAFE -> MintUi.primary(requireContext())
            LimitStatus.WARNING -> ContextCompat.getColor(requireContext(),R.color.status_warning)
            LimitStatus.EXCEEDED -> ContextCompat.getColor(requireContext(),R.color.status_exceeded)
        })
        binding.tvBudgetStatusInfo.text = getString(R.string.mint_used, eval.percentage)
    }

    private fun showEditGlobalBudgetDialog() {
        val dialogBinding = DialogEditLimitBinding.inflate(layoutInflater)
        dialogBinding.tilCategoryName.visibility = View.GONE
        dialogBinding.etMonthlyLimit.setText(pl.edu.finanseosobiste.util.Money.input(currentGlobalLimit))

        val dialog=BudgetDialogBuilder(requireContext()).setTitle(R.string.global_budget).setView(dialogBinding.root)
            .setPositiveButton(R.string.btn_save,null).setNegativeButton(R.string.btn_cancel,null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val amount=pl.edu.finanseosobiste.util.Money.parseOrNull(dialogBinding.etMonthlyLimit.text.toString())
            if(amount==null) dialogBinding.etMonthlyLimit.error=getString(R.string.invalid_limit)
            else dialog.saveWhenConfirmed(viewLifecycleOwner,viewModel.updateGlobalMonthlyLimit(amount))
        } };viewModel.drafts.attach("budget",dialog,dialogBinding.root,viewLifecycleOwner);dialog.show()
    }
    override fun onResume() { super.onResume();restoreDashboardDraft() }
    private fun restoreDashboardDraft() {
        if(viewModel.drafts.showing) return
        when(viewModel.drafts.key) {
            "budget" -> showEditGlobalBudgetDialog()
            "filters" -> if(viewModel.allCategories.value!=null) showFilters()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
