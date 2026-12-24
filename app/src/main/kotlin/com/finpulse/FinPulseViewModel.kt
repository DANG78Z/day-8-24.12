package com.finpulse

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.map
import com.finpulse.database.FinanceRepository
import com.finpulse.database.model
import com.finpulse.model.*
import com.finpulse.network.AuthRequest
import com.finpulse.network.syncApi
import com.finpulse.settings.ExportCsvUseCase
import com.finpulse.transactions.TransactionFilter
import com.finpulse.transactions.FilterUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class FinPulseViewModel @Inject constructor(private val repo:FinanceRepository,private val store:SettingsStore,
    @ApplicationContext private val context:Context):ViewModel(){
    val state=repo.state.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),FinanceState())
    val settings=store.settings.map<UserSettings,UserSettings?> { it }.stateIn(viewModelScope,SharingStarted.Eagerly,null)
    val filter=MutableStateFlow(TransactionFilter())
    @OptIn(ExperimentalCoroutinesApi::class)
    val pages=filter.flatMapLatest { value ->
        val f=FilterUseCase()(value)
        repo.pages(f.query,f.accountId,f.categoryId).map { page -> page.map { it.model() } }
    }.cachedIn(viewModelScope)
    private val _events=MutableSharedFlow<String>(extraBufferCapacity=8)
    val events=_events.asSharedFlow()
    init { launchAction { repo.initialize() } }

    private fun launchAction(block:suspend ()->Unit) = viewModelScope.launch {
        try{block()} catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(e:Exception){_events.emit(e.message ?: "Не удалось выполнить операцию")}
    }
    private fun modified() { enqueueBudgetCheck(context); if(!settings.value?.url.isNullOrBlank()) enqueueSync(context) }
    fun save(t:Transaction,onComplete:()->Unit)=launchAction { repo.save(t);modified();onComplete();_events.emit("Операция сохранена") }
    fun delete(id:String,onComplete:()->Unit)=launchAction {repo.delete(id);modified();onComplete();_events.emit("Операция удалена")}
    fun account(a:Account)=launchAction {repo.addAccount(a);modified();_events.emit("Счёт создан")}
    fun renameAccount(id:String,name:String)=launchAction {repo.renameAccount(id,name);modified();_events.emit("Название счёта обновлено")}
    fun budget(b:Budget)=launchAction {repo.saveBudget(b);enqueueBudgetCheck(context);_events.emit("Лимит сохранён")}
    fun deleteBudget(id:String)=launchAction {repo.deleteBudget(id)}
    fun dark(value:Boolean)=launchAction {store.dark(value)}
    fun lock(value:Boolean)=launchAction {store.lock(value)}
    fun currency(value:Currency)=launchAction {store.currency(value)}
    fun login(url:String,email:String,password:String)=launchAction{
        if(!settings.value?.url.isNullOrBlank()) { _events.emit("Сначала выйдите из аккаунта");return@launchAction }
        val result=syncApi(url).login(AuthRequest(email,password))
        store.connect(url,result.token);enqueueSync(context);_events.emit("Аккаунт подключён")
    }
    fun logout()=launchAction {store.logout();_events.emit("Аккаунт отключён")}
    fun synchronize()=launchAction {enqueueSync(context);_events.emit("Синхронизация запланирована")}
    fun export(uri:Uri)=launchAction{
        val csv=ExportCsvUseCase()(repo.snapshot())
        withContext(Dispatchers.IO){
            val stream=context.contentResolver.openOutputStream(uri) ?: error("Не удалось открыть файл")
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(csv) }
        }
        _events.emit("Выписка сохранена")
    }
    fun notify(message:String){_events.tryEmit(message)}
}
