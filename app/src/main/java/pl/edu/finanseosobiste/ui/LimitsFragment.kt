package pl.edu.finanseosobiste.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import pl.edu.finanseosobiste.R
import pl.edu.finanseosobiste.data.CategoryExpenseSummary
import pl.edu.finanseosobiste.databinding.DialogEditLimitBinding
import pl.edu.finanseosobiste.databinding.FragmentLimitsBinding

class LimitsFragment : Fragment() {

    private var _binding: FragmentLimitsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: BudgetViewModel by activityViewModels { AppViewModelFactory.from(requireContext()) }
    private lateinit var categoryLimitAdapter: CategoryLimitAdapter

    private val paletteColors = listOf(
        "#00897B", "#3949AB", "#D81B60", "#FB8C00", "#8E24AA", "#43A047"
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLimitsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        categoryLimitAdapter = CategoryLimitAdapter { summary ->
            showEditCategoryLimitDialog(summary)
        }

        binding.rvCategoryLimits.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = categoryLimitAdapter
        }

        viewModel.categorySummaries.observe(viewLifecycleOwner) { summaries ->
            categoryLimitAdapter.submitList(summaries)
            if(!viewModel.drafts.showing) {
                val key=viewModel.drafts.key
                if(key=="category") showAddCategoryDialog()
                else if(key?.startsWith("limit:")==true) summaries.firstOrNull { it.categoryId==key.substringAfter(":").toLongOrNull() }?.let { showEditCategoryLimitDialog(it) }
            }
        }

        binding.btnAddCategory.setOnClickListener {
            showAddCategoryDialog()
        }
    }

    private fun showEditCategoryLimitDialog(summary: CategoryExpenseSummary) {
        val dialogBinding = DialogEditLimitBinding.inflate(layoutInflater)
        dialogBinding.tilCategoryName.visibility = View.GONE
        dialogBinding.etMonthlyLimit.setText(pl.edu.finanseosobiste.util.Money.input(summary.monthlyLimit))

        val dialog=BudgetDialogBuilder(requireContext()).setTitle("${getString(R.string.dialog_edit_limit_title)}: ${AppSettings.category(requireContext(),summary.categoryName)}")
            .setView(dialogBinding.root).setPositiveButton(R.string.btn_save,null).setNegativeButton(R.string.btn_cancel,null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val amount=pl.edu.finanseosobiste.util.Money.parseOrNull(dialogBinding.etMonthlyLimit.text.toString())
            if(amount==null) dialogBinding.etMonthlyLimit.error=getString(R.string.invalid_limit)
            else dialog.saveWhenConfirmed(viewLifecycleOwner,viewModel.updateCategoryLimit(summary.categoryId,amount))
        } };viewModel.drafts.attach("limit:${summary.categoryId}",dialog,dialogBinding.root,viewLifecycleOwner);dialog.show()
    }
    private fun showAddCategoryDialog() {
        val fields=DialogEditLimitBinding.inflate(layoutInflater)
        val dialog=BudgetDialogBuilder(requireContext()).setTitle(R.string.dialog_add_category_title).setView(fields.root)
            .setPositiveButton(R.string.btn_save,null).setNegativeButton(R.string.btn_cancel,null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name=fields.etCategoryName.text.toString().trim()
            val amount=pl.edu.finanseosobiste.util.Money.parseOrNull(fields.etMonthlyLimit.text.toString())
            if(name.isBlank()) fields.etCategoryName.error=getString(R.string.invalid_category)
            else if(amount==null) fields.etMonthlyLimit.error=getString(R.string.invalid_limit)
            else dialog.saveWhenConfirmed(viewLifecycleOwner,viewModel.addCategory(name,amount,paletteColors.random()))
        } };viewModel.drafts.attach("category",dialog,fields.root,viewLifecycleOwner);dialog.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
