package com.finpulse

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import androidx.paging.compose.collectAsLazyPagingItems
import com.finpulse.analytics.AnalyticsScreen
import com.finpulse.budgets.BudgetsScreen
import com.finpulse.dashboard.DashboardScreen
import com.finpulse.model.Transaction
import com.finpulse.settings.SettingsScreen
import com.finpulse.transactions.AddTransactionSheet
import com.finpulse.transactions.TransactionsListScreen
import com.finpulse.ui.FinPulseTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.Serializable

@Serializable data object DashboardRoute
@Serializable data object TransactionsRoute
@Serializable data object BudgetsRoute
@Serializable data object AnalyticsRoute
@Serializable data object SettingsRoute

@AndroidEntryPoint
class MainActivity:FragmentActivity(){
    private val model:FinPulseViewModel by viewModels()
    private val authenticators=BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    private fun isDeviceAuthReady()=BiometricManager.from(this).canAuthenticate(authenticators)==BiometricManager.BIOMETRIC_SUCCESS
    private fun requestUnlock(success:()->Unit,failed:(String)->Unit){
        if(!isDeviceAuthReady()){failed("Включите биометрию или экранную блокировку в настройках устройства.");return}
        val prompt=BiometricPrompt(this,ContextCompat.getMainExecutor(this),object:BiometricPrompt.AuthenticationCallback(){
            override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){success()}
            override fun onAuthenticationError(errorCode:Int,errString:CharSequence){failed(errString.toString())}
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Продолжить в FinPulse")
            .setSubtitle("Подтвердите вход на устройстве").setAllowedAuthenticators(authenticators).build())
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,android.view.WindowManager.LayoutParams.FLAG_SECURE)
        setContent{
            val settings by model.settings.collectAsStateWithLifecycle()
            var unlocked by remember { mutableStateOf(false) }
            var lockError by remember { mutableStateOf("") }
            val current=settings
            FinPulseTheme(current?.dark ?: false){
                Surface(Modifier.fillMaxSize()){
                    when {
                        current==null -> Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
                        current.lock && !unlocked -> Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                            Text("FinPulse",style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold)
                            Text("Ваш финансовый обзор доступен после подтверждения.",modifier=Modifier.padding(vertical=12.dp))
                            Button(onClick={requestUnlock({unlocked=true},{lockError=it})}){Text("Продолжить")}
                            if(lockError.isNotBlank())Text(lockError,color=MaterialTheme.colorScheme.error)
                        }
                        else -> BottomBarNavHost(model,current,onLock={enabled->
                            if(enabled){
                                requestUnlock({unlocked=true;model.lock(true)},{model.notify(it)})
                            }else requestUnlock({model.lock(false)},{model.notify(it)})
                        })
                    }
                }
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomBarNavHost(model:FinPulseViewModel,settings:UserSettings,onLock:(Boolean)->Unit){
    val state by model.state.collectAsStateWithLifecycle()
    val filters by model.filter.collectAsStateWithLifecycle()
    val page=model.pages.collectAsLazyPagingItems()
    val nav=rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val destination=backStack?.destination
    val snack=remember{SnackbarHostState()}
    var sheet by remember {mutableStateOf(false)}
    var editing by remember {mutableStateOf<Transaction?>(null)}
    fun startNewTransaction(){editing=null;sheet=true}
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->if(uri!=null)model.export(uri)}
    val notification=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ granted -> if(!granted)model.notify("Уведомления отключены; лимиты видны в приложении.") }
    LaunchedEffect(Unit){
        if(Build.VERSION.SDK_INT>=33)notification.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(Unit){model.events.collect{snack.showSnackbar(it)}}
    Scaffold(
        topBar={CenterAlignedTopAppBar(title={Text("FinPulse",fontWeight=FontWeight.Bold)},actions={
            IconButton(onClick={nav.navigate(SettingsRoute){launchSingleTop=true}}){Icon(Icons.Default.Settings,contentDescription="Настройки")}
        })},
        snackbarHost={SnackbarHost(snack)},
        bottomBar={
            NavigationBar {
                val items=listOf(                Triple("Обзор",DashboardRoute,destination?.hasRoute<DashboardRoute>()==true),
                Triple("История",TransactionsRoute,destination?.hasRoute<TransactionsRoute>()==true),
                Triple("Планы",BudgetsRoute,destination?.hasRoute<BudgetsRoute>()==true),
                Triple("Отчёты",AnalyticsRoute,destination?.hasRoute<AnalyticsRoute>()==true))
                items.forEachIndexed { index,item ->
                    NavigationBarItem(selected=item.third,onClick={
                        nav.navigate(item.second){
                            popUpTo(nav.graph.findStartDestination().id){saveState=true}
                            launchSingleTop=true;restoreState=true
                        }
                    },icon={
                        when(index){
                            0->Icon(Icons.Default.Home,null)
                            1->Icon(Icons.AutoMirrored.Filled.List,null)
                            2->Text("◎",style=MaterialTheme.typography.titleLarge)
                            else->Text("◉",style=MaterialTheme.typography.titleLarge)
                        }
                    },label={Text(item.first)})
                }
            }
        }
    ){ padding->
        NavHost(navController=nav,startDestination=DashboardRoute,modifier=Modifier.padding(padding)){
            composable<DashboardRoute>{DashboardScreen(state,settings.currency,{model.currency(it)},::startNewTransaction,{nav.navigate(TransactionsRoute)})}
            composable<TransactionsRoute>{TransactionsListScreen(state,page,filters,{model.filter.value=it},::startNewTransaction,{editing=it;sheet=true})}
            composable<BudgetsRoute>{BudgetsScreen(state,{model.budget(it)},{model.deleteBudget(it)})}
            composable<AnalyticsRoute>{AnalyticsScreen(state,settings.currency,{model.currency(it)})}
            composable<SettingsRoute>{SettingsScreen(state,settings.dark,settings.lock,settings.url,{model.dark(it)},onLock,{model.account(it)},{id,name->model.renameAccount(id,name)},
                {url,email,password->model.login(url,email,password)},{model.logout()},{model.synchronize()},{export.launch("finpulse-transactions.csv")})}
        }
    }
    if(sheet)AddTransactionSheet(state,editing,{sheet=false},{t->model.save(t){sheet=false}},{id->model.delete(id){sheet=false}})
}
