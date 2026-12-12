package com.example.apkbuilder

enum class SourceType {
    ZIP,
    HTML,
    INLINE_HTML
}

enum class ScreenOrientation(val label: String, val manifestValue: Int) {
    AUTO("Auto Rotate", -1),
    PORTRAIT("Portrait", 1),
    LANDSCAPE("Landscape", 0)
}

data class WebProjectSource(
    val displayName: String,
    val sourceType: SourceType,
    val entryFile: String,
    val assets: Map<String, ByteArray>,
    val totalBytes: Long,
    val suggestedAppName: String,
    val htmlPreviewSnippet: String
) {
    val fileCount: Int get() = assets.size
}

data class ApkBuildConfig(
    val appName: String = "My Web App",
    val packageName: String = "com.web2apk.webapp",
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val enableJavaScript: Boolean = true,
    val enableDomStorage: Boolean = true,
    val enableZoom: Boolean = false,
    val fullscreen: Boolean = false,
    val orientation: ScreenOrientation = ScreenOrientation.AUTO,
    val iconPresetIndex: Int = 0,
    val customIconPngBytes: ByteArray? = null
)

data class BuiltApkInfo(
    val id: String,
    val fileName: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val filePath: String,
    val sizeBytes: Long,
    val assetCount: Int,
    val createdAtMillis: Long,
    val sha256Fingerprint: String,
    val downloadedToPublicDownloads: Boolean = false,
    val publicDisplayPath: String? = null
)

sealed interface BuildStage {
    data object Idle : BuildStage
    data class Running(val step: String, val progress: Float, val logs: List<String>) : BuildStage
    data class Success(val apk: BuiltApkInfo, val logs: List<String>) : BuildStage
    data class Error(val message: String, val logs: List<String>) : BuildStage
}
