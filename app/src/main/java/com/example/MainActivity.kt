package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.GeoTagViewModel
import com.example.ui.components.ReplaceGpsDialog
import com.example.ui.screens.GeotagWorkspaceScreen
import com.example.ui.screens.LogsAndSetupScreen
import com.example.ui.screens.TaggedGalleryScreen
import com.example.ui.theme.GeoTagGpxTheme

enum class AppDestination(val tag: String) {
    GEOTAG("nav_geotag"),
    TAGGED("nav_tagged"),
    LOGS_SETUP("nav_logs_setup"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GeoTagGpxTheme {
                GeoTagAppRoot()
            }
        }
    }
}

@Composable
fun GeoTagAppRoot(
    viewModel: GeoTagViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(AppDestination.GEOTAG) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    BackHandler(enabled = currentTab != AppDestination.GEOTAG) {
        currentTab = AppDestination.GEOTAG
    }

    uiState.pendingConflict?.let { conflict ->
        ReplaceGpsDialog(
            prompt = conflict,
            onDecision = viewModel::resolveConflict,
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = { DestinationIcon(dest, selected, uiState.taggedRecords.size) },
                                label = { Text(destinationLabel(dest)) },
                                modifier = Modifier.testTag(dest.tag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = dest },
                                icon = { DestinationIcon(dest, selected, uiState.taggedRecords.size) },
                                label = { Text(destinationLabel(dest)) },
                                modifier = Modifier.testTag(dest.tag),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)

                    when (currentTab) {
                        AppDestination.GEOTAG -> {
                            GeotagWorkspaceScreen(
                                uiState = uiState,
                                settings = settings,
                                onPickGpx = viewModel::loadGpxFile,
                                onPickPhotos = viewModel::addPickedPhotos,
                                onPickInputFolder = viewModel::loadInputFolder,
                                onClearPhotos = viewModel::clearInputPhotos,
                                onRemovePhoto = viewModel::removeInputPhoto,
                                onPickOutputFolder = viewModel::setOutputFolder,
                                onOpenSettingsTab = { currentTab = AppDestination.LOGS_SETUP },
                                onStartGeotagging = viewModel::startGeotagging,
                                onCancelGeotagging = viewModel::cancelGeotagging,
                                modifier = contentModifier,
                            )
                        }

                        AppDestination.TAGGED -> {
                            TaggedGalleryScreen(
                                records = uiState.taggedRecords,
                                onSaveToGallery = viewModel::exportTaggedPhotoToGallery,
                                onClearVault = viewModel::clearInternalVault,
                                modifier = contentModifier,
                            )
                        }

                        AppDestination.LOGS_SETUP -> {
                            LogsAndSetupScreen(
                                uiState = uiState,
                                settings = settings,
                                onUpdateTimeOffsetMinutes = viewModel::updateTimeOffsetMinutes,
                                onUpdateMaxMatchDeltaSeconds = viewModel::updateMaxMatchDeltaSeconds,
                                onUpdateConflictMode = viewModel::updateConflictMode,
                                onExportLog = viewModel::exportLogToUri,
                                onNotifyMessage = viewModel::showMessage,
                                modifier = contentModifier,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun destinationLabel(dest: AppDestination): String {
    return when (dest) {
        AppDestination.GEOTAG -> stringResource(R.string.nav_geotag)
        AppDestination.TAGGED -> stringResource(R.string.nav_tagged)
        AppDestination.LOGS_SETUP -> stringResource(R.string.nav_logs_setup)
    }
}

@Composable
private fun DestinationIcon(
    dest: AppDestination,
    selected: Boolean,
    taggedCount: Int,
) {
    when (dest) {
        AppDestination.GEOTAG -> Icon(
            imageVector = if (selected) Icons.Filled.GpsFixed else Icons.Outlined.GpsFixed,
            contentDescription = stringResource(R.string.nav_geotag),
        )

        AppDestination.TAGGED -> {
            val icon = if (selected) Icons.Filled.PhotoLibrary else Icons.Outlined.PhotoLibrary
            if (taggedCount > 0) {
                BadgedBox(badge = { Badge { Text(taggedCount.toString()) } }) {
                    Icon(imageVector = icon, contentDescription = stringResource(R.string.nav_tagged))
                }
            } else {
                Icon(imageVector = icon, contentDescription = stringResource(R.string.nav_tagged))
            }
        }

        AppDestination.LOGS_SETUP -> Icon(
            imageVector = if (selected) Icons.Filled.Terminal else Icons.Outlined.Terminal,
            contentDescription = stringResource(R.string.nav_logs_setup),
        )
    }
}
