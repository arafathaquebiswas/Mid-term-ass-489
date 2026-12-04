package com.cse489.smartlandmarks.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cse489.smartlandmarks.AppContainer
import com.cse489.smartlandmarks.BuildConfig
import com.cse489.smartlandmarks.domain.Landmark
import com.cse489.smartlandmarks.ui.activity.ActivityScreen
import com.cse489.smartlandmarks.ui.activity.ActivityViewModel
import com.cse489.smartlandmarks.ui.add.AddLandmarkViewModel
import com.cse489.smartlandmarks.ui.add.AddViewScreen
import com.cse489.smartlandmarks.ui.components.ConnectionBanner
import com.cse489.smartlandmarks.ui.components.DeleteConfirmDialog
import com.cse489.smartlandmarks.ui.components.KeyRejectedBanner
import com.cse489.smartlandmarks.ui.components.LandmarkDetailSheet
import com.cse489.smartlandmarks.ui.components.MessageDialog
import com.cse489.smartlandmarks.ui.components.SettingsDialog
import com.cse489.smartlandmarks.ui.list.LandmarkListScreen
import com.cse489.smartlandmarks.ui.list.LandmarkListViewModel
import com.cse489.smartlandmarks.ui.map.MapScreen
import com.cse489.smartlandmarks.ui.map.MapViewModel

/** The four bottom-navigation tabs required by the exam. */
enum class TopLevelDestination(val route: String, val label: String, val title: String, val icon: ImageVector) {
    MAP("map", "Map", "Landmarks Map", Icons.Filled.Place),
    LANDMARKS("landmarks", "Landmarks", "Landmarks", Icons.AutoMirrored.Filled.List),
    ACTIVITY("activity", "Activity", "Visit Activity", Icons.Filled.DateRange),
    ADD_VIEW("add_view", "Add/View", "Add / View", Icons.Filled.Add),
}

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SmartLandmarksApp(container: AppContainer) {
    val messenger = container.messenger
    val appViewModel: AppViewModel = viewModel {
        AppViewModel(
            landmarkRepository = container.landmarkRepository,
            visitRepository = container.visitRepository,
            settings = container.settings,
            locationProvider = container.locationProvider,
            messenger = messenger,
            isOnline = container.isOnline,
        )
    }
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val isOnline by appViewModel.isOnline.collectAsStateWithLifecycle()
    val outstanding by appViewModel.outstandingVisits.collectAsStateWithLifecycle()
    val isRefreshing by appViewModel.isRefreshing.collectAsStateWithLifecycle()
    val scoreRange by appViewModel.scoreRange.collectAsStateWithLifecycle()
    val selected by appViewModel.selectedLandmark.collectAsStateWithLifecycle()
    val visitingId by appViewModel.visitingLandmarkId.collectAsStateWithLifecycle()
    val apiKey by appViewModel.apiKey.collectAsStateWithLifecycle()
    val keyRejected by appViewModel.keyRejected.collectAsStateWithLifecycle()
    val dialog by messenger.dialog.collectAsStateWithLifecycle()
    val settingsVisible by messenger.settingsVisible.collectAsStateWithLifecycle()

    // Success messages → Snackbar (requirement 9).
    LaunchedEffect(messenger, snackbarHostState) {
        messenger.snackbars.collect { message ->
            val result = snackbarHostState.showSnackbar(
                message = message.text,
                actionLabel = message.actionLabel,
                withDismissAction = message.actionLabel == null,
                duration = if (message.long || message.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) message.onAction?.invoke()
        }
    }

    // Visiting needs the GPS position: ask for location permission first when necessary.
    var pendingVisit by remember { mutableStateOf<Landmark?>(null) }
    val visitPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val landmark = pendingVisit
        pendingVisit = null
        if (grants.values.any { it }) {
            landmark?.let(appViewModel::visit)
        } else {
            messenger.error("Location permission needed", "Allow location access to visit landmarks.")
        }
    }
    val requestVisit: (Landmark) -> Unit = { landmark ->
        if (container.locationProvider.hasPermission()) {
            appViewModel.visit(landmark)
        } else {
            pendingVisit = landmark
            visitPermission.launch(LOCATION_PERMISSIONS)
        }
    }
    var confirmDelete by remember { mutableStateOf<Landmark?>(null) }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentTab = TopLevelDestination.entries.firstOrNull { tab ->
        backStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true
    } ?: TopLevelDestination.MAP

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(currentTab.title) },
                actions = {
                    if (isRefreshing) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = { appViewModel.refresh(userInitiated = true) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh landmarks")
                        }
                    }
                    IconButton(onClick = messenger::showSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "API key settings")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                TopLevelDestination.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == currentTab,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            if (keyRejected) KeyRejectedBanner(onChangeKey = messenger::showSettings)
            ConnectionBanner(isOnline = isOnline, outstandingVisits = outstanding)
            NavHost(
                navController = navController,
                startDestination = TopLevelDestination.MAP.route,
                modifier = Modifier.weight(1f),
            ) {
                composable(TopLevelDestination.MAP.route) {
                    val vm: MapViewModel = viewModel { MapViewModel(container.landmarkRepository) }
                    MapScreen(vm, scoreRange, onLandmarkClick = appViewModel::select)
                }
                composable(TopLevelDestination.LANDMARKS.route) {
                    val vm: LandmarkListViewModel = viewModel { LandmarkListViewModel(container.landmarkRepository) }
                    LandmarkListScreen(
                        viewModel = vm,
                        keyRejected = keyRejected,
                        scoreRange = scoreRange,
                        isRefreshing = isRefreshing,
                        onRefresh = { appViewModel.refresh(userInitiated = true) },
                        onLandmarkClick = appViewModel::select,
                    )
                }
                composable(TopLevelDestination.ACTIVITY.route) {
                    val vm: ActivityViewModel = viewModel { ActivityViewModel(container.visitRepository, messenger) }
                    ActivityScreen(vm)
                }
                composable(TopLevelDestination.ADD_VIEW.route) {
                    val appContext = LocalContext.current.applicationContext
                    val vm: AddLandmarkViewModel = viewModel {
                        AddLandmarkViewModel(
                            appContext = appContext,
                            repository = container.landmarkRepository,
                            locationProvider = container.locationProvider,
                            messenger = messenger,
                            isOnline = container.isOnline,
                            hasApiKey = { container.settings.currentKey().isNotBlank() },
                        )
                    }
                    AddViewScreen(vm, messenger, viewerUrl = BuildConfig.API_BASE_URL, onRestore = appViewModel::restore)
                }
            }
        }
    }

    selected?.let { landmark ->
        LandmarkDetailSheet(
            landmark = landmark,
            scoreRange = scoreRange,
            isVisiting = visitingId == landmark.id,
            onVisit = { requestVisit(landmark) },
            onDelete = { confirmDelete = landmark },
            onDismiss = appViewModel::clearSelection,
        )
    }
    confirmDelete?.let { landmark ->
        DeleteConfirmDialog(
            landmark = landmark,
            onConfirm = {
                confirmDelete = null
                appViewModel.delete(landmark)
            },
            onDismiss = { confirmDelete = null },
        )
    }
    dialog?.let { MessageDialog(it, onDismiss = messenger::dismissDialog) }
    if (settingsVisible) {
        SettingsDialog(
            currentKey = apiKey,
            onSave = appViewModel::saveApiKey,
            onDismiss = messenger::hideSettings,
        )
    }
}
