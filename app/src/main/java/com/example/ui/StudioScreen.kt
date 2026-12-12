package com.example.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Html
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.Web2ApkUiState
import com.example.apkbuilder.ApkBuildConfig
import com.example.apkbuilder.ApkPackager
import com.example.apkbuilder.BuildStage
import com.example.apkbuilder.IconGenerator
import com.example.apkbuilder.ScreenOrientation
import com.example.apkbuilder.SourceType
import com.example.apkbuilder.WebProjectSource
import com.example.apkbuilder.WebSourceExtractor
import com.example.ui.theme.ConsoleBackground
import com.example.ui.theme.ConsoleTextAmber
import com.example.ui.theme.ConsoleTextCyan
import com.example.ui.theme.ConsoleTextGreen

@Composable
fun StudioScreen(
    state: Web2ApkUiState,
    onPickZip: () -> Unit,
    onPickHtml: () -> Unit,
    onOpenHtmlEditor: () -> Unit,
    onLoadSample: () -> Unit,
    onClearSource: () -> Unit,
    onOpenPreview: () -> Unit,
    onPickCustomIcon: () -> Unit,
    onSelectIconPreset: (Int) -> Unit,
    onAppNameChange: (String) -> Unit,
    onSyncPackage: () -> Unit,
    onPackageChange: (String) -> Unit,
    onVersionNameChange: (String) -> Unit,
    onVersionCodeChange: (String) -> Unit,
    onJavaScriptChange: (Boolean) -> Unit,
    onDomStorageChange: (Boolean) -> Unit,
    onZoomChange: (Boolean) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onOrientationChange: (ScreenOrientation) -> Unit,
    onBuildApk: () -> Unit,
    onDownloadApk: (com.example.apkbuilder.BuiltApkInfo) -> Unit,
    onShareApk: (com.example.apkbuilder.BuiltApkInfo) -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                HeroStudioBanner()
            }

            item {
                SourcePickerCard(
                    source = state.source,
                    isLoading = state.isLoadingSource,
                    error = state.sourceError,
                    onPickZip = onPickZip,
                    onPickHtml = onPickHtml,
                    onOpenHtmlEditor = onOpenHtmlEditor,
                    onLoadSample = onLoadSample,
                    onClearSource = onClearSource,
                    onOpenPreview = onOpenPreview
                )
            }

            item {
                AnimatedVisibility(
                    visible = state.source != null,
                    enter = fadeIn() + expandVertically()
                ) {
                    ApkConfigCard(
                        config = state.config,
                        onPickCustomIcon = onPickCustomIcon,
                        onSelectIconPreset = onSelectIconPreset,
                        onAppNameChange = onAppNameChange,
                        onSyncPackage = onSyncPackage,
                        onPackageChange = onPackageChange,
                        onVersionNameChange = onVersionNameChange,
                        onVersionCodeChange = onVersionCodeChange,
                        onJavaScriptChange = onJavaScriptChange,
                        onDomStorageChange = onDomStorageChange,
                        onZoomChange = onZoomChange,
                        onFullscreenChange = onFullscreenChange,
                        onOrientationChange = onOrientationChange
                    )
                }
            }

            item {
                BuildAndExportCard(
                    hasSource = state.source != null,
                    buildStage = state.buildStage,
                    onBuildApk = onBuildApk,
                    onDownloadApk = onDownloadApk,
                    onShareApk = onShareApk,
                    onOpenDownloads = onOpenDownloads
                )
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun HeroStudioBanner() {
    Card(
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_studio_hero_1796791198606),
                contentDescription = "Web2APK studio banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xEE081124),
                                Color(0xBB0D1B3E),
                                Color(0x33081124)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF2563EB).copy(alpha = 0.9f)
                ) {
                    Text(
                        text = stringResource(R.string.hero_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Column(modifier = Modifier.fillMaxWidth(0.75f)) {
                    Text(
                        text = stringResource(R.string.hero_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.hero_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SourcePickerCard(
    source: WebProjectSource?,
    isLoading: Boolean,
    error: String?,
    onPickZip: () -> Unit,
    onPickHtml: () -> Unit,
    onOpenHtmlEditor: () -> Unit,
    onLoadSample: () -> Unit,
    onClearSource: () -> Unit,
    onOpenPreview: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "1. Select Web Source",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Import a .zip website bundle or standalone .html file",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SourceTileButton(
                    icon = Icons.Default.FolderZip,
                    label = stringResource(R.string.pick_zip_label),
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = onPickZip,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pick_zip_button")
                )
                SourceTileButton(
                    icon = Icons.Default.Html,
                    label = stringResource(R.string.pick_html_label),
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = onPickHtml,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pick_html_button")
                )
                SourceTileButton(
                    icon = Icons.Default.Code,
                    label = stringResource(R.string.quick_html_label),
                    accent = MaterialTheme.colorScheme.tertiary,
                    onClick = onOpenHtmlEditor,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("write_html_button")
                )
            }

            if (isLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    Text("Inspecting web archive...", style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (error != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (source == null && !isLoading) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Need a quick starter page?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = onLoadSample,
                            modifier = Modifier.testTag("load_sample_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Starter Template")
                        }
                    }
                }
            }

            if (source != null) {
                LoadedSourceSummary(
                    source = source,
                    onOpenPreview = onOpenPreview,
                    onClear = onClearSource
                )
            }
        }
    }
}

@Composable
private fun SourceTileButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier.minimumInteractiveComponentSize()
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LoadedSourceSummary(
    source: WebProjectSource,
    onOpenPreview: () -> Unit,
    onClear: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = when (source.sourceType) {
                                SourceType.ZIP -> "ZIP"
                                SourceType.HTML -> "HTML"
                                SourceType.INLINE_HTML -> "CODE"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Column {
                        Text(
                            text = source.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Entry: ${source.entryFile} • ${source.fileCount} files • ${ApkPackager.formatSize(source.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("clear_source_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Remove source")
                }
            }

            if (source.assets.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    source.assets.keys.take(6).forEach { asset ->
                        AssistChip(
                            onClick = {},
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = asset,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                    if (source.assets.size > 6) {
                        AssistChip(
                            onClick = {},
                            label = { Text("+${source.assets.size - 6} more", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenPreview,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("preview_source_button")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.preview_button))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApkConfigCard(
    config: ApkBuildConfig,
    onPickCustomIcon: () -> Unit,
    onSelectIconPreset: (Int) -> Unit,
    onAppNameChange: (String) -> Unit,
    onSyncPackage: () -> Unit,
    onPackageChange: (String) -> Unit,
    onVersionNameChange: (String) -> Unit,
    onVersionCodeChange: (String) -> Unit,
    onJavaScriptChange: (Boolean) -> Unit,
    onDomStorageChange: (Boolean) -> Unit,
    onZoomChange: (Boolean) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onOrientationChange: (ScreenOrientation) -> Unit
) {
    val pkgValid = WebSourceExtractor.isValidPackageName(config.packageName)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("2. APK Identity & Settings", style = MaterialTheme.typography.titleLarge)
            }

            // Icon Studio row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ApkIconPreview(
                    appName = config.appName,
                    presetIndex = config.iconPresetIndex,
                    customIconPng = config.customIconPngBytes
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("APK Launcher Icon", style = MaterialTheme.typography.titleMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconGenerator.PRESETS.forEach { preset ->
                            val selected = config.customIconPngBytes == null && config.iconPresetIndex == preset.id
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(preset.startColor), Color(preset.endColor))
                                        )
                                    )
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { onSelectIconPreset(preset.id) }
                                    .minimumInteractiveComponentSize()
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onPickCustomIcon,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("pick_icon_button")
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Icon Image", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            OutlinedTextField(
                value = config.appName,
                onValueChange = onAppNameChange,
                label = { Text("App Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_name_input")
            )

            OutlinedTextField(
                value = config.packageName,
                onValueChange = onPackageChange,
                label = { Text("Package Name (Application ID)") },
                isError = !pkgValid,
                supportingText = {
                    if (!pkgValid) {
                        Text("Use lowercase dot-separated segments, e.g. com.web2apk.myapp")
                    }
                },
                trailingIcon = {
                    IconButton(onClick = onSyncPackage) {
                        Icon(Icons.Default.Refresh, contentDescription = "Generate package name from app name")
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("package_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = config.versionName,
                    onValueChange = onVersionNameChange,
                    label = { Text("Version Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = config.versionCode.toString(),
                    onValueChange = onVersionCodeChange,
                    label = { Text("Version Code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

            Text("WebView Runtime", style = MaterialTheme.typography.titleMedium)

            SettingSwitchRow("JavaScript Engine", "Run interactive JS & frameworks", config.enableJavaScript, onJavaScriptChange)
            SettingSwitchRow("Local DOM Storage", "Persist localStorage & app data", config.enableDomStorage, onDomStorageChange)
            SettingSwitchRow("Pinch-to-Zoom", "Allow touch zoom controls", config.enableZoom, onZoomChange)
            SettingSwitchRow("Fullscreen Mode", "Hide Android status & title bars", config.fullscreen, onFullscreenChange)

            Text("Screen Orientation", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScreenOrientation.entries.forEach { mode ->
                    FilterChip(
                        selected = config.orientation == mode,
                        onClick = { onOrientationChange(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ApkIconPreview(
    appName: String,
    presetIndex: Int,
    customIconPng: ByteArray?
) {
    val preset = IconGenerator.PRESETS.getOrElse(presetIndex) { IconGenerator.PRESETS.first() }
    val customBitmap = remember(customIconPng) {
        customIconPng?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }

    Box(
        modifier = Modifier
            .size(74.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(preset.startColor), Color(preset.endColor))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (customBitmap != null) {
            Image(
                bitmap = customBitmap,
                contentDescription = "Selected APK icon",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = appName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W",
                style = MaterialTheme.typography.headlineLarge,
                color = Color(preset.accentColor),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BuildAndExportCard(
    hasSource: Boolean,
    buildStage: BuildStage,
    onBuildApk: () -> Unit,
    onDownloadApk: (com.example.apkbuilder.BuiltApkInfo) -> Unit,
    onShareApk: (com.example.apkbuilder.BuiltApkInfo) -> Unit,
    onOpenDownloads: () -> Unit
) {
    val isRunning = buildStage is BuildStage.Running

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("3. Build & Download APK", style = MaterialTheme.typography.titleLarge)
            }

            Button(
                onClick = onBuildApk,
                enabled = hasSource && !isRunning,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("build_apk_button")
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Packaging Signed APK...")
                } else {
                    Icon(Icons.Default.Android, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.build_apk_button), style = MaterialTheme.typography.titleMedium)
                }
            }

            if (buildStage is BuildStage.Running) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { buildStage.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = buildStage.step,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            val logs = when (buildStage) {
                is BuildStage.Running -> buildStage.logs
                is BuildStage.Success -> buildStage.logs
                is BuildStage.Error -> buildStage.logs
                BuildStage.Idle -> emptyList()
            }

            if (logs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ConsoleBackground
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        logs.forEach { line ->
                            val lineColor = when {
                                line.startsWith("[DONE]") -> ConsoleTextGreen
                                line.startsWith("[FAIL]") || line.startsWith("[ERR]") -> Color(0xFFF87171)
                                line.startsWith("[SIGN]") -> ConsoleTextAmber
                                else -> ConsoleTextCyan
                            }
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall,
                                color = lineColor
                            )
                        }
                    }
                }
            }

            if (buildStage is BuildStage.Error) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = buildStage.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            }

            if (buildStage is BuildStage.Success) {
                val apk = buildStage.apk
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "APK Built & Signed Ready!",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }

                        Text(
                            text = "${apk.fileName} • ${ApkPackager.formatSize(apk.sizeBytes)} • v1+v2 Signed",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )

                        if (apk.downloadedToPublicDownloads && apk.publicDisplayPath != null) {
                            Text(
                                text = "Saved in ${apk.publicDisplayPath} (No USB or PC needed)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onDownloadApk(apk) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("download_apk_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (apk.downloadedToPublicDownloads) "Save Again" else "Download APK",
                                    maxLines = 1
                                )
                            }

                            OutlinedButton(
                                onClick = { onShareApk(apk) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_apk_button")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.share_apk_button), maxLines = 1)
                            }
                        }

                        if (apk.downloadedToPublicDownloads) {
                            OutlinedButton(
                                onClick = onOpenDownloads,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("open_downloads_button")
                            ) {
                                Text("Open Downloads Folder to Install")
                            }
                        }
                    }
                }
            }
        }
    }
}
