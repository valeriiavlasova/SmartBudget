package pl.edu.finanseosobiste.ui

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Spinner
import android.widget.AdapterView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.*
import java.lang.ref.WeakReference

/** A small saved-state draft; values never enter exported backups. */
class FormDrafts(private val state: SavedStateHandle) {
    private var dialog=WeakReference<AlertDialog>(null)
    val key: String? get()=state["form_key"]
    val showing get()=dialog.get()?.isShowing==true
    fun read(key: String): Bundle=if(this.key==key) Bundle(state.get<Bundle>("form_values") ?: Bundle()) else Bundle()
    fun put(key: String,name: String,value: java.io.Serializable?) {
        val data=read(key);data.putSerializable(name,value);state["form_key"]=key;state["form_values"]=data
    }
    fun clear() { state["form_key"]=null;state["form_values"]=null }
    fun attach(key: String,window: AlertDialog,root: View,owner: LifecycleOwner) {
        val previous=read(key)
        state["form_key"]=key;state["form_values"]=previous
        dialog=WeakReference(window)
        val fields=mutableListOf<View>()
        fun walk(view: View) {
            if(view is EditText || view is Spinner) fields.add(view)
            else if(view is ViewGroup) for(i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(root)
        fields.forEachIndexed { index,view ->
            val name="field_$index"
            if(view is EditText) {
                if(previous.containsKey(name)) view.setText(previous.getString(name))
                view.addTextChangedListener { if(this@FormDrafts.key==key && dialog.get()===window) put(key,name,it.toString()) }
                put(key,name,view.text.toString())
            } else if(view is Spinner) {
                if(previous.containsKey(name)) view.setSelection(previous.getInt(name).coerceIn(0,(view.count-1).coerceAtLeast(0)))
                view.onItemSelectedListener=object: AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent:AdapterView<*>?,v:View?,position:Int,id:Long) { if(this@FormDrafts.key==key && dialog.get()===window) put(key,name,position) }
                    override fun onNothingSelected(parent:AdapterView<*>?) {}
                }
            }
        }
        window.setOnCancelListener { if(dialog.get()===window) clear() }
        val observer=object: DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) { window.dismiss();owner.lifecycle.removeObserver(this) }
        }
        owner.lifecycle.addObserver(observer)
        window.setOnDismissListener { owner.lifecycle.removeObserver(observer) }
        window.window?.decorView?.post { window.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener { clear();window.dismiss() } }
    }
}
