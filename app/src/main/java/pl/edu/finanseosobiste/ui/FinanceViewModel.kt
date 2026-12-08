package pl.edu.finanseosobiste.ui

import androidx.lifecycle.*
import kotlinx.coroutines.*
import pl.edu.finanseosobiste.data.*
import pl.edu.finanseosobiste.R

class FinanceViewModel(private val repository: FinanceRepository,private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO):ViewModel() {
    val accounts=repository.accounts
    val balances=repository.balances
    val entries=repository.entries
    val savingsGoals=repository.savingsGoals
    val message=MutableLiveData<Int?>()
    var onSaved: (() -> Unit)?=null
    val busy=MutableLiveData(false)
    private fun action(block:suspend ()->Unit):Deferred<Boolean> = viewModelScope.async {
        if(busy.value==true) return@async false
        busy.value=true
        try { withContext(ioDispatcher) { block() };message.value=R.string.saved_success;onSaved?.invoke();true }
        catch(e:CancellationException) { throw e }
        catch(e:FinanceRuleException) { message.value=if(e.rule==FinanceRule.NOT_FOUND) R.string.record_not_found else R.string.save_error;false }
        catch(_:Exception) { message.value=R.string.save_error;false }
        finally { busy.value=false }
    }
    fun addAccount(name:String,opening:Long)=action { repository.addAccount(name,opening) }
    fun editAccount(account:Account)=action { repository.updateAccount(account) }
    fun income(id:Long,title:String,amount:Long,date:Long)=action { repository.income(id,title,amount,date) }
    fun transfer(from:Long,to:Long,amount:Long,date:Long,title:String)=action { repository.transfer(from,to,amount,date,title) }
    fun editEntry(id:Long,title:String,amount:Long,from:Long,to:Long?,timestamp:Long)=action { repository.editEntry(id,title,amount,from,to,timestamp) }
    fun remove(entry:CashEntry)=action { repository.removeEntry(entry) }
}
