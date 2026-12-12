package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.apkbuilder.SourceType
import com.example.ui.DownloadsScreen
import com.example.ui.InlineHtmlEditorDialog
import com.example.ui.StudioScreen
import com.example.ui.WebSourcePreviewDialog
import com.example.ui.theme.Web2ApkTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Web2ApkTheme {
                Web2ApkApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Web2ApkApp(viewModel: Web2ApkViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let { viewModel.pickFileFromUri(it, SourceType.ZIP) } }
    )

    val htmlPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let { viewModel.pickFileFromUri(it, SourceType.HTML) } }
    )

    val iconPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let { viewModel.pickCustomIcon(it) } }
    )

    if (state.selectedTab == StudioTab.DOWNLOADS) {
        BackHandler {
            viewModel.selectTab(StudioTab.CONVERT)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = state.selectedTab == StudioTab.CONVERT,
                            onClick = { viewModel.selectTab(StudioTab.CONVERT) },
                            icon = {
                                Icon(
                                    imageVector = if (state.selectedTab == StudioTab.CONVERT) {
                                        Icons.Filled.Build
                                    } else {
                                        Icons.Outlined.Build
                                    },
                                    contentDescription = stringResource(R.string.tab_converter)
                                )
                            },
                            label = { Text(stringResource(R.string.tab_converter)) },
                            modifier = Modifier.testTag("nav_convert_tab")
                        )
                        NavigationBarItem(
                            selected = state.selectedTab == StudioTab.DOWNLOADS,
                            onClick = { viewModel.selectTab(StudioTab.DOWNLOADS) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (state.builtApks.isNotEmpty()) {
                                            Badge { Text(state.builtApks.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (state.selectedTab == StudioTab.DOWNLOADS) {
                                            Icons.Filled.DownloadDone
                                        } else {
                                            Icons.Outlined.DownloadDone
                                        },
                                        contentDescription = stringResource(R.string.tab_builds)
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.tab_builds)) },
                            modifier = Modifier.testTag("nav_downloads_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        NavigationRailItem(
                            selected = state.selectedTab == StudioTab.CONVERT,
                            onClick = { viewModel.selectTab(StudioTab.CONVERT) },
                            icon = {
                                Icon(
                                    imageVector = if (state.selectedTab == StudioTab.CONVERT) {
                                        Icons.Filled.Build
                                    } else {
                                        Icons.Outlined.Build
                                    },
                                    contentDescription = stringResource(R.string.tab_converter)
                                )
                            },
                            label = { Text(stringResource(R.string.tab_converter)) },
                            modifier = Modifier.testTag("rail_convert_tab")
                        )
                        NavigationRailItem(
                            selected = state.selectedTab == StudioTab.DOWNLOADS,
                            onClick = { viewModel.selectTab(StudioTab.DOWNLOADS) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (state.builtApks.isNotEmpty()) {
                                            Badge { Text(state.builtApks.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (state.selectedTab == StudioTab.DOWNLOADS) {
                                            Icons.Filled.DownloadDone
                                        } else {
                                            Icons.Outlined.DownloadDone
                                        },
                                        contentDescription = stringResource(R.string.tab_builds)
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.tab_builds)) },
                            modifier = Modifier.testTag("rail_downloads_tab")
                        )
                    }
                }

                when (state.selectedTab) {
                    StudioTab.CONVERT -> {
                        StudioScreen(
                            state = state,
                            onPickZip = {
                                zipPicker.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/x-zip-compressed",
                                        "application/octet-stream",
                                        "*/*"
                                    )
                                )
                            },
                            onPickHtml = {
                                htmlPicker.launch(
                                    arrayOf("text/html", "application/xhtml+xml", "*/*")
                                )
                            },
                            onOpenHtmlEditor = viewModel::openHtmlEditor,
                            onLoadSample = viewModel::loadSampleTemplate,
                            onClearSource = viewModel::clearSource,
                            onOpenPreview = viewModel::openPreview,
                            onPickCustomIcon = {
                                iconPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onSelectIconPreset = viewModel::selectIconPreset,
                            onAppNameChange = viewModel::updateAppName,
                            onSyncPackage = viewModel::syncPackageFromAppName,
                            onPackageChange = viewModel::updatePackageName,
                            onVersionNameChange = viewModel::updateVersionName,
                            onVersionCodeChange = viewModel::updateVersionCode,
                            onJavaScriptChange = viewModel::updateJavaScript,
                            onDomStorageChange = viewModel::updateDomStorage,
                            onZoomChange = viewModel::updateZoom,
                            onFullscreenChange = viewModel::updateFullscreen,
                            onOrientationChange = viewModel::updateOrientation,
                            onBuildApk = viewModel::buildApk,
                            onDownloadApk = viewModel::downloadApkToDevice,
                            onShareApk = viewModel::shareApk,
                            onOpenDownloads = viewModel::openDownloadsFolder,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    StudioTab.DOWNLOADS -> {
                        DownloadsScreen(
                            builds = state.builtApks,
                            onDownloadApk = viewModel::downloadApkToDevice,
                            onShareApk = viewModel::shareApk,
                            onDeleteApk = viewModel::deleteBuild,
                            onGoToConverter = { viewModel.selectTab(StudioTab.CONVERT) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    val currentSource = state.source
    if (state.showPreviewDialog && currentSource != null) {
        WebSourcePreviewDialog(
            source = currentSource,
            config = state.config,
            onDismiss = viewModel::closePreview
        )
    }

    if (state.showHtmlEditorDialog) {
        InlineHtmlEditorDialog(
            initialTitle = state.config.appName,
            initialHtml = state.inlineHtmlDraft,
            onDismiss = viewModel::closeHtmlEditor,
            onApply = viewModel::applyInlineHtml
        )
    }
}
