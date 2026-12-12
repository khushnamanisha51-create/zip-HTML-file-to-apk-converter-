package com.example.apkbuilder

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

object WebSourceExtractor {

    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 40L * 1024L * 1024L // 40 MB safety cap
    private val TITLE_REGEX = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun fromUri(context: Context, uri: Uri, forcedType: SourceType? = null): WebProjectSource {
        val resolver = context.contentResolver
        val fileName = queryDisplayName(context, uri) ?: when (forcedType) {
            SourceType.ZIP -> "website.zip"
            SourceType.HTML -> "index.html"
            else -> "project"
        }
        val bytes = resolver.openInputStream(uri)?.use { it.readBytesWithLimit(MAX_TOTAL_UNCOMPRESSED_BYTES) }
            ?: throw IllegalStateException("Could not open the selected file.")

        if (bytes.isEmpty()) {
            throw IllegalArgumentException("The selected file is empty.")
        }

        val isZipByMagic = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte())

        val lowerName = fileName.lowercase()
        val mime = resolver.getType(uri)?.lowercase().orEmpty()
        val headerText = String(bytes, 0, minOf(bytes.size, 512), StandardCharsets.UTF_8).trimStart()
        val looksLikeHtml = headerText.startsWith("<!doctype", ignoreCase = true) ||
            headerText.startsWith("<html", ignoreCase = true) ||
            headerText.contains("<body", ignoreCase = true) ||
            headerText.contains("<head", ignoreCase = true)

        val resolvedType = when {
            forcedType == SourceType.ZIP || lowerName.endsWith(".zip") || mime.contains("zip") || isZipByMagic ->
                SourceType.ZIP
            forcedType == SourceType.HTML || lowerName.endsWith(".html") || lowerName.endsWith(".htm") || mime.contains("html") || looksLikeHtml ->
                SourceType.HTML
            else -> throw IllegalArgumentException("Please select a .zip archive or an .html / .htm file.")
        }

        return when (resolvedType) {
            SourceType.ZIP -> fromZipBytes(fileName, bytes)
            SourceType.HTML, SourceType.INLINE_HTML -> fromHtmlBytes(fileName, bytes, resolvedType)
        }
    }

    fun fromZipBytes(displayName: String, zipBytes: ByteArray): WebProjectSource {
        val rawEntries = linkedMapOf<String, ByteArray>()
        var totalSize = 0L

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val rawName = entry.name.replace('\\', '/').trimStart('/')
                if (!entry.isDirectory &&
                    rawName.isNotEmpty() &&
                    !rawName.contains("..") &&
                    !rawName.startsWith("__MACOSX/") &&
                    !rawName.endsWith(".DS_Store")
                ) {
                    val data = zis.readBytesWithLimit(MAX_TOTAL_UNCOMPRESSED_BYTES - totalSize)
                    totalSize += data.size
                    if (totalSize > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                        throw IllegalArgumentException("ZIP uncompressed content exceeds 40 MB limit.")
                    }
                    rawEntries[rawName] = data
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (rawEntries.isEmpty()) {
            throw IllegalArgumentException("This ZIP archive contains no readable files.")
        }

        val normalizedEntries = stripCommonRootDirectory(rawEntries)
        val entryFile = detectEntryHtml(normalizedEntries.keys)
            ?: throw IllegalArgumentException("No HTML file (such as index.html) found inside the ZIP archive.")

        val entryHtml = String(normalizedEntries[entryFile] ?: ByteArray(0), StandardCharsets.UTF_8)
        val suggestedName = extractHtmlTitle(entryHtml)
            ?: displayName.substringBeforeLast('.').toReadableAppName()

        return WebProjectSource(
            displayName = displayName,
            sourceType = SourceType.ZIP,
            entryFile = entryFile,
            assets = normalizedEntries,
            totalBytes = totalSize,
            suggestedAppName = suggestedName,
            htmlPreviewSnippet = entryHtml.take(2000)
        )
    }

    fun fromHtmlBytes(
        displayName: String,
        htmlBytes: ByteArray,
        type: SourceType = SourceType.HTML
    ): WebProjectSource {
        val htmlText = String(htmlBytes, StandardCharsets.UTF_8)
        val suggestedName = extractHtmlTitle(htmlText)
            ?: displayName.substringBeforeLast('.').toReadableAppName()

        return WebProjectSource(
            displayName = displayName,
            sourceType = type,
            entryFile = "index.html",
            assets = mapOf("index.html" to htmlBytes),
            totalBytes = htmlBytes.size.toLong(),
            suggestedAppName = suggestedName,
            htmlPreviewSnippet = htmlText.take(2000)
        )
    }

    fun fromInlineHtml(title: String, htmlText: String): WebProjectSource {
        val cleanTitle = title.ifBlank { "Quick HTML App" }
        val bytes = htmlText.toByteArray(StandardCharsets.UTF_8)
        return fromHtmlBytes("$cleanTitle.html", bytes, SourceType.INLINE_HTML)
    }

    internal fun stripCommonRootDirectory(entries: Map<String, ByteArray>): Map<String, ByteArray> {
        if (entries.isEmpty()) return entries
        val firstSegments = entries.keys.mapNotNull { path ->
            val slash = path.indexOf('/')
            if (slash > 0) path.substring(0, slash) else null
        }
        if (firstSegments.size == entries.size) {
            val common = firstSegments.first()
            if (firstSegments.all { it == common }) {
                val prefix = "$common/"
                return entries.mapKeys { (key, _) -> key.removePrefix(prefix) }
            }
        }
        return entries
    }

    internal fun detectEntryHtml(paths: Set<String>): String? {
        val lowerMap = paths.associateBy { it.lowercase() }
        lowerMap["index.html"]?.let { return it }
        lowerMap["index.htm"]?.let { return it }
        paths.firstOrNull { !it.contains('/') && (it.endsWith(".html", true) || it.endsWith(".htm", true)) }
            ?.let { return it }
        paths.firstOrNull { it.endsWith("/index.html", true) || it.endsWith("/index.htm", true) }
            ?.let { return it }
        return paths.firstOrNull { it.endsWith(".html", true) || it.endsWith(".htm", true) }
    }

    internal fun extractHtmlTitle(html: String): String? {
        val match = TITLE_REGEX.find(html) ?: return null
        val raw = match.groupValues[1]
            .replace(Regex("\\s+"), " ")
            .trim()
        return raw.takeIf { it.isNotEmpty() && it.length <= 36 }
    }

    fun sanitizePackageName(appName: String): String {
        val slug = appName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "")
            .ifEmpty { "webapp" }
            .let { if (it.first().isDigit()) "app$it" else it }
            .take(24)
        return "com.web2apk.$slug"
    }

    fun isValidPackageName(pkg: String): Boolean {
        return Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$").matches(pkg)
    }

    private fun String.toReadableAppName(): String {
        return replace(Regex("[_-]+"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            .ifEmpty { "My Web App" }
            .take(30)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun InputStream.readBytesWithLimit(limit: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = read(buf)
            if (read <= 0) break
            total += read
            if (total > limit) {
                throw IllegalArgumentException("Input exceeds maximum allowed size of 40 MB.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }
}
