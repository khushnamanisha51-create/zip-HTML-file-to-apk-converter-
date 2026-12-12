package com.example

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.apkbuilder.ApkBuildConfig
import com.example.apkbuilder.ApkPackager
import com.example.apkbuilder.BuildHistoryStore
import com.example.apkbuilder.BuildStage
import com.example.apkbuilder.BuiltApkInfo
import com.example.apkbuilder.IconGenerator
import com.example.apkbuilder.ScreenOrientation
import com.example.apkbuilder.SourceType
import com.example.apkbuilder.WebProjectSource
import com.example.apkbuilder.WebSourceExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class StudioTab {
    CONVERT,
    DOWNLOADS
}

data class Web2ApkUiState(
    val selectedTab: StudioTab = StudioTab.CONVERT,
    val source: WebProjectSource? = null,
    val isLoadingSource: Boolean = false,
    val sourceError: String? = null,
    val config: ApkBuildConfig = ApkBuildConfig(),
    val buildStage: BuildStage = BuildStage.Idle,
    val builtApks: List<BuiltApkInfo> = emptyList(),
    val showPreviewDialog: Boolean = false,
    val showHtmlEditorDialog: Boolean = false,
    val inlineHtmlDraft: String = Web2ApkViewModel.DEFAULT_SAMPLE_HTML,
    val snackbarMessage: String? = null
)

class Web2ApkViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(Web2ApkUiState())
    val uiState: StateFlow<Web2ApkUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val saved = BuildHistoryStore.loadBuilds(getApplication())
            _uiState.update { it.copy(builtApks = saved) }
        }
    }

    fun selectTab(tab: StudioTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun pickFileFromUri(uri: Uri, forcedType: SourceType?) {
        _uiState.update {
            it.copy(
                isLoadingSource = true,
                sourceError = null,
                buildStage = BuildStage.Idle
            )
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    WebSourceExtractor.fromUri(getApplication(), uri, forcedType)
                }
            }.onSuccess { extracted ->
                applyLoadedSource(extracted)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingSource = false,
                        sourceError = err.message ?: "Failed to read the selected file."
                    )
                }
            }
        }
    }

    fun loadSampleTemplate() {
        val sample = WebSourceExtractor.fromInlineHtml("Pocket Counter", DEFAULT_SAMPLE_HTML)
        applyLoadedSource(sample)
    }

    fun openHtmlEditor() {
        val currentHtml = _uiState.value.source?.let { src ->
            src.assets[src.entryFile]?.decodeToString()
        } ?: _uiState.value.inlineHtmlDraft
        _uiState.update {
            it.copy(
                inlineHtmlDraft = currentHtml,
                showHtmlEditorDialog = true
            )
        }
    }

    fun closeHtmlEditor() {
        _uiState.update { it.copy(showHtmlEditorDialog = false) }
    }

    fun applyInlineHtml(appTitle: String, htmlContent: String) {
        if (htmlContent.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "HTML content cannot be empty.") }
            return
        }
        val source = WebSourceExtractor.fromInlineHtml(appTitle, htmlContent)
        _uiState.update {
            it.copy(
                showHtmlEditorDialog = false,
                inlineHtmlDraft = htmlContent
            )
        }
        applyLoadedSource(source)
    }

    private fun applyLoadedSource(source: WebProjectSource) {
        val suggestedName = source.suggestedAppName
        val suggestedPkg = WebSourceExtractor.sanitizePackageName(suggestedName)
        _uiState.update { state ->
            state.copy(
                isLoadingSource = false,
                sourceError = null,
                source = source,
                buildStage = BuildStage.Idle,
                config = state.config.copy(
                    appName = suggestedName,
                    packageName = suggestedPkg
                )
            )
        }
    }

    fun clearSource() {
        _uiState.update {
            it.copy(
                source = null,
                sourceError = null,
                buildStage = BuildStage.Idle
            )
        }
    }

    fun pickCustomIcon(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    IconGenerator.decodeAndNormalizeUri(getApplication(), uri)
                }
            }.onSuccess { pngBytes ->
                _uiState.update {
                    it.copy(
                        config = it.config.copy(customIconPngBytes = pngBytes),
                        snackbarMessage = "Custom launcher icon applied."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.message ?: "Could not load icon image.")
                }
            }
        }
    }

    fun selectIconPreset(index: Int) {
        _uiState.update {
            it.copy(config = it.config.copy(iconPresetIndex = index, customIconPngBytes = null))
        }
    }

    fun updateAppName(name: String) {
        _uiState.update { it.copy(config = it.config.copy(appName = name.take(36))) }
    }

    fun syncPackageFromAppName() {
        val currentName = _uiState.value.config.appName
        _uiState.update {
            it.copy(
                config = it.config.copy(
                    packageName = WebSourceExtractor.sanitizePackageName(currentName)
                )
            )
        }
    }

    fun updatePackageName(pkg: String) {
        val clean = pkg.lowercase().filter { it.isLetterOrDigit() || it == '.' || it == '_' }
        _uiState.update { it.copy(config = it.config.copy(packageName = clean)) }
    }

    fun updateVersionName(ver: String) {
        _uiState.update { it.copy(config = it.config.copy(versionName = ver.take(16))) }
    }

    fun updateVersionCode(codeText: String) {
        val code = codeText.filter { it.isDigit() }.toIntOrNull()?.coerceAtLeast(1) ?: 1
        _uiState.update { it.copy(config = it.config.copy(versionCode = code)) }
    }

    fun updateJavaScript(enabled: Boolean) {
        _uiState.update { it.copy(config = it.config.copy(enableJavaScript = enabled)) }
    }

    fun updateDomStorage(enabled: Boolean) {
        _uiState.update { it.copy(config = it.config.copy(enableDomStorage = enabled)) }
    }

    fun updateZoom(enabled: Boolean) {
        _uiState.update { it.copy(config = it.config.copy(enableZoom = enabled)) }
    }

    fun updateFullscreen(enabled: Boolean) {
        _uiState.update { it.copy(config = it.config.copy(fullscreen = enabled)) }
    }

    fun updateOrientation(orientation: ScreenOrientation) {
        _uiState.update { it.copy(config = it.config.copy(orientation = orientation)) }
    }

    fun openPreview() {
        if (_uiState.value.source != null) {
            _uiState.update { it.copy(showPreviewDialog = true) }
        }
    }

    fun closePreview() {
        _uiState.update { it.copy(showPreviewDialog = false) }
    }

    fun buildApk() {
        val current = _uiState.value
        val source = current.source ?: run {
            _uiState.update { it.copy(snackbarMessage = "Select a ZIP or HTML file first.") }
            return
        }

        if (!WebSourceExtractor.isValidPackageName(current.config.packageName)) {
            _uiState.update {
                it.copy(
                    buildStage = BuildStage.Error(
                        "Invalid package ID. Example: com.web2apk.myapp",
                        listOf("[ERR] Invalid packageName: ${current.config.packageName}")
                    )
                )
            }
            return
        }

        val initialLogs = listOf("[INIT] Source: ${source.displayName} (${source.fileCount} files)")
        _uiState.update {
            it.copy(buildStage = BuildStage.Running("Starting build pipeline...", 0.05f, initialLogs))
        }

        viewModelScope.launch {
            val collectedLogs = initialLogs.toMutableList()
            runCatching {
                withContext(Dispatchers.IO) {
                    ApkPackager.buildApk(
                        context = getApplication(),
                        source = source,
                        config = current.config
                    ) { step, progress, log ->
                        collectedLogs.add(log)
                        _uiState.update {
                            it.copy(
                                buildStage = BuildStage.Running(
                                    step = step,
                                    progress = progress,
                                    logs = collectedLogs.toList()
                                )
                            )
                        }
                    }
                }
            }.onSuccess { built ->
                val publicPath = runCatching {
                    withContext(Dispatchers.IO) {
                        ApkPackager.saveToPublicDownloads(getApplication(), built)
                    }
                }.getOrNull()

                val finalizedBuilt = if (publicPath != null) {
                    collectedLogs.add("[SAVE] Saved to $publicPath")
                    built.copy(
                        downloadedToPublicDownloads = true,
                        publicDisplayPath = publicPath
                    )
                } else {
                    built
                }

                val updatedList = listOf(finalizedBuilt) + _uiState.value.builtApks
                withContext(Dispatchers.IO) {
                    BuildHistoryStore.saveBuilds(getApplication(), updatedList)
                }
                _uiState.update {
                    it.copy(
                        buildStage = BuildStage.Success(finalizedBuilt, collectedLogs.toList()),
                        builtApks = updatedList,
                        snackbarMessage = if (publicPath != null) "APK saved to $publicPath" else null
                    )
                }
            }.onFailure { err ->
                collectedLogs.add("[FAIL] ${err.message ?: "Unexpected error"}")
                _uiState.update {
                    it.copy(
                        buildStage = BuildStage.Error(
                            err.message ?: "APK build failed.",
                            collectedLogs.toList()
                        )
                    )
                }
            }
        }
    }

    fun downloadApkToDevice(apk: BuiltApkInfo) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ApkPackager.saveToPublicDownloads(getApplication(), apk)
                }
            }.onSuccess { savedPath ->
                val updatedList = _uiState.value.builtApks.map {
                    if (it.id == apk.id) {
                        it.copy(downloadedToPublicDownloads = true, publicDisplayPath = savedPath)
                    } else it
                }
                withContext(Dispatchers.IO) {
                    BuildHistoryStore.saveBuilds(getApplication(), updatedList)
                }
                val updatedSuccess = (_uiState.value.buildStage as? BuildStage.Success)?.let { s ->
                    if (s.apk.id == apk.id) {
                        s.copy(
                            apk = s.apk.copy(
                                downloadedToPublicDownloads = true,
                                publicDisplayPath = savedPath
                            )
                        )
                    } else s
                }
                _uiState.update {
                    it.copy(
                        builtApks = updatedList,
                        buildStage = updatedSuccess ?: it.buildStage,
                        snackbarMessage = "Saved to $savedPath"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.message ?: "Failed to save APK to Downloads.")
                }
            }
        }
    }

    fun shareApk(apk: BuiltApkInfo) {
        runCatching {
            ApkPackager.shareApk(getApplication(), apk)
        }.onFailure { err ->
            _uiState.update { it.copy(snackbarMessage = err.message ?: "Unable to share APK.") }
        }
    }

    fun openDownloadsFolder() {
        ApkPackager.openDownloadsFolder(getApplication())
    }

    fun deleteBuild(apk: BuiltApkInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(apk.filePath).delete() }
            val updated = _uiState.value.builtApks.filterNot { it.id == apk.id }
            BuildHistoryStore.saveBuilds(getApplication(), updated)
            _uiState.update { state ->
                val stage = if ((state.buildStage as? BuildStage.Success)?.apk?.id == apk.id) {
                    BuildStage.Idle
                } else state.buildStage
                state.copy(
                    builtApks = updated,
                    buildStage = stage,
                    snackbarMessage = "Removed ${apk.fileName}"
                )
            }
        }
    }

    companion object {
        val DEFAULT_SAMPLE_HTML = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>Pocket Counter</title>
              <style>
                * { box-sizing: border-box; font-family: system-ui, sans-serif; }
                body {
                  margin: 0; min-height: 100vh; display: flex; flex-direction: column;
                  align-items: center; justify-content: center; padding: 24px;
                  background: linear-gradient(145deg, #0f172a, #1e3a8a); color: #f8fafc;
                }
                .card {
                  width: 100%; max-width: 340px; padding: 28px; border-radius: 24px;
                  background: rgba(255,255,255,0.09); border: 1px solid rgba(255,255,255,0.16);
                  text-align: center; backdrop-filter: blur(12px);
                }
                h1 { margin: 0 0 8px; font-size: 20px; color: #93c5fd; }
                .count { font-size: 64px; font-weight: 800; margin: 16px 0; }
                .row { display: flex; gap: 12px; justify-content: center; }
                button {
                  flex: 1; padding: 14px; border: 0; border-radius: 14px; font-size: 18px;
                  font-weight: 700; cursor: pointer;
                }
                .minus { background: #334155; color: #fff; }
                .plus { background: #10b981; color: #052e16; }
                .reset { margin-top: 12px; width: 100%; background: transparent; color: #cbd5e1; border: 1px solid #475569; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Pocket Counter</h1>
                <div class="count" id="val">0</div>
                <div class="row">
                  <button class="minus" onclick="upd(-1)">-1</button>
                  <button class="plus" onclick="upd(1)">+1</button>
                </div>
                <button class="reset" onclick="rst()">Reset</button>
              </div>
              <script>
                let n = Number(localStorage.getItem('cnt') || 0);
                const el = document.getElementById('val');
                const render = () => { el.textContent = n; localStorage.setItem('cnt', n); };
                const upd = (d) => { n += d; render(); };
                const rst = () => { n = 0; render(); };
                render();
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
