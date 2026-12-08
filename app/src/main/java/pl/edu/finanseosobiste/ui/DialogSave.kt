package pl.edu.finanseosobiste.ui

import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch

internal fun AlertDialog.saveWhenConfirmed(owner: LifecycleOwner,result: Deferred<Boolean>,onSaved: ()->Unit = {}) {
    getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=false
    getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled=false
    setCancelable(false)
    owner.lifecycleScope.launch {
        try { if(result.await()) { onSaved();dismiss() } }
        finally { if(isShowing) {
            getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=true
            getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled=true
            setCancelable(true)
        } }
    }
}
