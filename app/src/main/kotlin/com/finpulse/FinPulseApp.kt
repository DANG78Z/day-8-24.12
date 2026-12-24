package com.finpulse

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.finpulse.database.FinanceRepository
import com.finpulse.model.*
import com.finpulse.network.*
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent
import retrofit2.HttpException
import java.util.concurrent.TimeUnit

@HiltAndroidApp
class FinPulseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val manager = requireNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel("budgets", "Лимиты бюджета", NotificationManager.IMPORTANCE_DEFAULT))
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("budget-check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BudgetWorker>(12,TimeUnit.HOURS).build())
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("periodic-sync", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(6,TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}
@EntryPoint @InstallIn(SingletonComponent::class)
interface WorkerDependencies {
    fun repository(): FinanceRepository
    fun settingsStore(): SettingsStore
}
fun enqueueSync(context: Context) {
    WorkManager.getInstance(context).enqueueUniqueWork("sync",ExistingWorkPolicy.APPEND_OR_REPLACE,
        OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
}
fun enqueueBudgetCheck(context: Context) {
    WorkManager.getInstance(context).enqueueUniqueWork("budget-now",ExistingWorkPolicy.APPEND_OR_REPLACE,
        OneTimeWorkRequestBuilder<BudgetWorker>().build())
}
class SyncWorker(context: Context, params: WorkerParameters): CoroutineWorker(context,params) {
    override suspend fun doWork(): Result {
        val dependencies=EntryPointAccessors.fromApplication(applicationContext,WorkerDependencies::class.java)
        return try {
            val credentials=dependencies.settingsStore().credentials() ?: return Result.success()
            if(!NetworkMonitor(applicationContext).isOnline()) return Result.retry()
            val repo=dependencies.repository()
            repo.initialize()
            val (accounts,sent)=repo.syncPayload()
            val response=syncApi(credentials.first,credentials.second).sync(SyncRequest(accounts,sent))
            // Игнорируем ответ, если пользователь отключил учётную запись во время запроса.
            if(dependencies.settingsStore().credentials()!=credentials) return Result.success()
            repo.merge(sent,response.acceptedIds.toSet(),response.accounts,response.transactions)
            enqueueBudgetCheck(applicationContext)
            Result.success()
        } catch(e:kotlinx.coroutines.CancellationException) { throw e }
        catch(e:HttpException) { if(e.code() in 400..499 && e.code()!=429) Result.failure() else Result.retry() }
        catch(_:Exception){Result.retry()}
    }
}
class BudgetWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork():Result {
        return try {
            if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(applicationContext,android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                return Result.success()
            val manager=NotificationManagerCompat.from(applicationContext)
            if(!manager.areNotificationsEnabled()) return Result.success()
            val repo=EntryPointAccessors.fromApplication(applicationContext,WorkerDependencies::class.java).repository()
            val state=repo.snapshot()
            repo.checkBudgets().forEach { (budget,level) ->
                val title=state.categories.find { it.id==budget.categoryId }?.title ?: "Категория"
                val pending=PendingIntent.getActivity(applicationContext,0,Intent(applicationContext,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val notification=NotificationCompat.Builder(applicationContext,"budgets")
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(if(level==100) "Лимит достигнут" else "Предупреждение о бюджете")
                    .setContentText("$title: использовано не менее $level% лимита.")
                    .setContentIntent(pending).setAutoCancel(true).build()
                manager.notify(budget.id.hashCode(),notification)
            }
            Result.success()
        } catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){Result.retry()}
    }
}
