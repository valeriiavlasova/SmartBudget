package pl.edu.finanseosobiste.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.appcompat.app.AlertDialog

/** Applies the access gate to separate dialog windows as well as the activity. */
class BudgetDialogBuilder(context: Context): AlertDialog.Builder(context) {
    private val owner: MainActivity?=run {
        var current: Context?=context
        while(current is ContextWrapper && current !is MainActivity) current=current.baseContext
        current as? MainActivity
    }
    override fun create(): AlertDialog=super.create().also { owner?.registerProtectedDialog(it) }
}
