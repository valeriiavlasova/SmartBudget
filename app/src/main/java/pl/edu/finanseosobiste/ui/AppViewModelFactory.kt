package pl.edu.finanseosobiste.ui

import android.content.Context
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import pl.edu.finanseosobiste.FinanseApplication
import pl.edu.finanseosobiste.data.FinanceRepository

class AppViewModelFactory(private val repository: FinanceRepository): ViewModelProvider.Factory {
    override fun <T: ViewModel> create(modelClass: Class<T>,extras: CreationExtras): T {
        val model=when(modelClass) {
            BudgetViewModel::class.java -> BudgetViewModel(repository,state=extras.createSavedStateHandle())
            FinanceViewModel::class.java -> FinanceViewModel(repository)
            HistoryForecastModel::class.java -> HistoryForecastModel(repository)
            else -> error("Unknown ViewModel")
        }
        @Suppress("UNCHECKED_CAST")
        return model as T
    }
    companion object { fun from(context: Context)=AppViewModelFactory((context.applicationContext as FinanseApplication).repository) }
}
