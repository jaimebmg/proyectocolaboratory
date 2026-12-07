package app.irremote.universal.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.irremote.universal.AppContainer
import app.irremote.universal.ui.screens.ButtonEditorScreen
import app.irremote.universal.ui.screens.CodesScreen
import app.irremote.universal.ui.screens.ExplorerScreen
import app.irremote.universal.ui.screens.HomeScreen
import app.irremote.universal.ui.screens.MacroEditorScreen
import app.irremote.universal.ui.screens.NoIrScreen
import app.irremote.universal.ui.screens.RemoteScreen
import app.irremote.universal.ui.screens.SettingsScreen
import app.irremote.universal.ui.screens.WizardScreen
import app.irremote.universal.ui.theme.IrRemoteTheme
import kotlinx.coroutines.launch

private const val ROUTE_HOME = "home"
private const val ROUTE_REMOTE = "remote/{deviceId}"
private const val ROUTE_EDITOR = "editor/{deviceId}/{buttonId}/{keyId}"
private const val ROUTE_WIZARD = "wizard"
private const val ROUTE_MACRO = "macro/{macroId}"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_CODES = "codes/{deviceId}"
private const val ROUTE_EXPLORER = "explorer/{deviceId}/{keyId}"

@Composable
fun AppRoot(container: AppContainer) {
    val factory = remember { AppViewModelFactory(container) }
    val vm: MainViewModel = viewModel(factory = factory)
    val data by vm.data.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()

    IrRemoteTheme(mode = data.settings.theme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var noIrDismissed by rememberSaveable { mutableStateOf(false) }
            if (!vm.hasEmitter && !noIrDismissed) {
                NoIrScreen(onContinue = { noIrDismissed = true })
            } else if (!loaded) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                AppNav(vm = vm, factory = factory)
            }
        }
    }
}

@Composable
private fun AppNav(vm: MainViewModel, factory: AppViewModelFactory) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            val text = context.getString(event.messageRes, *event.args.toTypedArray())
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(text)
            }
        }
    }

    fun back() {
        if (nav.previousBackStackEntry != null) nav.popBackStack()
    }

    NavHost(navController = nav, startDestination = ROUTE_HOME) {
        composable(ROUTE_HOME) {
            HomeScreen(
                vm = vm,
                snackbar = snackbar,
                onOpenDevice = { id -> nav.navigate("remote/$id") },
                onAddDevice = { nav.navigate(ROUTE_WIZARD) },
                onOpenMacro = { id -> nav.navigate("macro/$id") },
                onAddMacro = { nav.navigate("macro/new") },
                onSettings = { nav.navigate(ROUTE_SETTINGS) },
            )
        }
        composable(
            route = ROUTE_REMOTE,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType }),
        ) { entry ->
            val deviceId = entry.arguments?.getString("deviceId").orEmpty()
            RemoteScreen(
                vm = vm,
                deviceId = deviceId,
                snackbar = snackbar,
                onBack = { back() },
                onOpenEditor = { buttonId, keyId -> nav.navigate("editor/$deviceId/$buttonId/$keyId") },
                onNewMacro = { nav.navigate("macro/new") },
                onOpenExplorer = { nav.navigate("explorer/$deviceId/none") },
                onOpenCodes = { nav.navigate("codes/$deviceId") },
            )
        }
        composable(
            route = ROUTE_EXPLORER,
            arguments = listOf(
                navArgument("deviceId") { type = NavType.StringType },
                navArgument("keyId") { type = NavType.StringType },
            ),
        ) { entry ->
            ExplorerScreen(
                vm = vm,
                ex = viewModel<ExplorerViewModel>(factory = factory),
                deviceId = entry.arguments?.getString("deviceId").orEmpty(),
                presetKeyId = entry.arguments?.getString("keyId").orEmpty(),
                snackbar = snackbar,
                onBack = { back() },
                onOpenCodes = { nav.navigate("codes/${entry.arguments?.getString("deviceId").orEmpty()}") },
            )
        }
        composable(
            route = ROUTE_CODES,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType }),
        ) { entry ->
            CodesScreen(
                vm = vm,
                cv = viewModel<CodesViewModel>(factory = factory),
                deviceId = entry.arguments?.getString("deviceId").orEmpty(),
                snackbar = snackbar,
                onBack = { back() },
            )
        }
        composable(
            route = ROUTE_EDITOR,
            arguments = listOf(
                navArgument("deviceId") { type = NavType.StringType },
                navArgument("buttonId") { type = NavType.StringType },
                navArgument("keyId") { type = NavType.StringType },
            ),
        ) { entry ->
            ButtonEditorScreen(
                vm = vm,
                deviceId = entry.arguments?.getString("deviceId").orEmpty(),
                buttonId = entry.arguments?.getString("buttonId").orEmpty(),
                presetKeyId = entry.arguments?.getString("keyId").orEmpty(),
                snackbar = snackbar,
                onBack = { back() },
                onOpenExplorer = { keyId ->
                    nav.navigate("explorer/${entry.arguments?.getString("deviceId").orEmpty()}/${keyId.ifBlank { "none" }}")
                },
            )
        }
        composable(ROUTE_WIZARD) {
            val wizard: WizardViewModel = viewModel(factory = factory)
            WizardScreen(
                vm = vm,
                wiz = wizard,
                snackbar = snackbar,
                onClose = { back() },
                onCreated = { id ->
                    nav.navigate("remote/$id") { popUpTo(ROUTE_HOME) }
                },
            )
        }
        composable(
            route = ROUTE_MACRO,
            arguments = listOf(navArgument("macroId") { type = NavType.StringType }),
        ) { entry ->
            MacroEditorScreen(
                vm = vm,
                macroId = entry.arguments?.getString("macroId").orEmpty(),
                snackbar = snackbar,
                onBack = { back() },
            )
        }
        composable(ROUTE_SETTINGS) {
            SettingsScreen(vm = vm, updates = viewModel(factory = factory), snackbar = snackbar, onBack = { back() })
        }
    }
}
