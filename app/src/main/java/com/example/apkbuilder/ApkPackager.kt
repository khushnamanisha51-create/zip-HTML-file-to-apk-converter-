package com.example.apkbuilder

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/**
 * Orchestrates converting a WebProjectSource (ZIP or HTML) into a signed APK
 * and exporting/downloading/sharing it cleanly with zero broad storage permissions.
 */
object ApkPackager {

    fun buildApk(
        context: Context,
        source: WebProjectSource,
        config: ApkBuildConfig,
        onProgress: (step: String, progress: Float, log: String) -> Unit
    ): BuiltApkInfo {
        val appName = config.appName.trim().ifEmpty { "My Web App" }
        val pkg = config.packageName.trim()
        require(WebSourceExtractor.isValidPackageName(pkg)) {
            "Invalid package name '$pkg'. Use format like com.example.myapp"
        }

        onProgress("Compiling AndroidManifest.xml...", 0.15f, "[AXML] Encoding manifest ($pkg v${config.versionName})")
        val manifestBytes = AxmlEncoder.encodeManifest(config.copy(appName = appName))

        onProgress("Building resource table...", 0.30f, "[ARSC] Packaging @string/app_name & @drawable/ic_launcher")
        val arscBytes = ArscEncoder.encode(pkg, appName)

        onProgress("Preparing launcher icon...", 0.45f, "[ICON] Generating 192x192 PNG launcher asset")
        val iconBytes = config.customIconPngBytes ?: IconGenerator.generatePresetIconPng(appName, config.iconPresetIndex)

        onProgress("Compiling Dalvik classes.dex...", 0.60f, "[DEX] Building WebHostActivity (JS=${config.enableJavaScript}, Zoom=${config.enableZoom})")
        val dexBytes = DexBuilder.buildWebHostDex(config, source.entryFile)

        onProgress("Bundling web assets (${source.fileCount} files)...", 0.75f, "[ASSETS] Bundling ${source.fileCount} files under assets/www/")
        val entries = linkedMapOf<String, ByteArray>()
        entries["AndroidManifest.xml"] = manifestBytes
        entries["resources.arsc"] = arscBytes
        entries["classes.dex"] = dexBytes
        entries[ArscEncoder.ICON_ASSET_PATH] = iconBytes

        for ((relPath, data) in source.assets) {
            val clean = relPath.trimStart('/')
            entries["assets/www/$clean"] = data
        }

        onProgress("Signing APK (v1 JAR + v2 Block)...", 0.90f, "[SIGN] Applying RSA-2048 v1 + APK Signature Scheme v2")
        val keyDir = File(context.filesDir, "keystore")
        val signingMaterial = ApkSigner.loadOrCreateSigningKey(keyDir)

        val safeSlug = appName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "webapp" }
        val fileName = "${safeSlug}_v${config.versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.apk"
        val buildsDir = File(context.filesDir, "builds").apply { mkdirs() }
        val uniqueFileName = if (File(buildsDir, fileName).exists()) {
            "${safeSlug}_${System.currentTimeMillis() % 10000}.apk"
        } else {
            fileName
        }
        val outputFile = File(buildsDir, uniqueFileName)

        ApkSigner.buildAndSignApk(entries, outputFile, signingMaterial)
        onProgress("Build complete!", 1.0f, "[DONE] Generated $uniqueFileName (${formatSize(outputFile.length())})")

        return BuiltApkInfo(
            id = UUID.randomUUID().toString(),
            fileName = uniqueFileName,
            appName = appName,
            packageName = pkg,
            versionName = config.versionName,
            versionCode = config.versionCode,
            filePath = outputFile.absolutePath,
            sizeBytes = outputFile.length(),
            assetCount = source.fileCount,
            createdAtMillis = System.currentTimeMillis(),
            sha256Fingerprint = signingMaterial.sha256Fingerprint
        )
    }

    /**
     * Downloads/exports the built APK into the device's public Downloads/Web2APK folder
     * using MediaStore.Downloads on Android 10+ (zero permissions required) or
     * app-external Downloads on older Android.
     */
    fun saveToPublicDownloads(context: Context, apk: BuiltApkInfo): String {
        val sourceFile = File(apk.filePath)
        require(sourceFile.exists()) { "APK file no longer exists on disk." }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, apk.fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Web2APK")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Unable to create file in Downloads.")
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Failed to write APK to Downloads.")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/Web2APK/${apk.fileName}"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Web2APK").apply { mkdirs() }
            val dest = File(dir, apk.fileName)
            sourceFile.copyTo(dest, overwrite = true)
            dest.absolutePath
        }
    }

    fun shareApk(context: Context, apk: BuiltApkInfo) {
        val file = File(apk.filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${apk.appName} (${apk.fileName})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share or Save ${apk.fileName}")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    fun openDownloadsFolder(context: Context) {
        val intent = Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
            else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
        }
    }
}
