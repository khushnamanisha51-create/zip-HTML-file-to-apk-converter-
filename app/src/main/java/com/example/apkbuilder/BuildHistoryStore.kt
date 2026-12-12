package com.example.apkbuilder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object BuildHistoryStore {

    private const val INDEX_FILE = "builds_index.json"

    fun loadBuilds(context: Context): List<BuiltApkInfo> {
        val indexFile = File(context.filesDir, INDEX_FILE)
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val path = obj.getString("filePath")
                    if (File(path).exists()) {
                        add(
                            BuiltApkInfo(
                                id = obj.getString("id"),
                                fileName = obj.getString("fileName"),
                                appName = obj.getString("appName"),
                                packageName = obj.getString("packageName"),
                                versionName = obj.getString("versionName"),
                                versionCode = obj.getInt("versionCode"),
                                filePath = path,
                                sizeBytes = obj.getLong("sizeBytes"),
                                assetCount = obj.getInt("assetCount"),
                                createdAtMillis = obj.getLong("createdAtMillis"),
                                sha256Fingerprint = obj.optString("sha256Fingerprint", ""),
                                downloadedToPublicDownloads = obj.optBoolean("downloadedToPublicDownloads", false),
                                publicDisplayPath = obj.optString("publicDisplayPath", "").ifEmpty { null }
                            )
                        )
                    }
                }
            }.sortedByDescending { it.createdAtMillis }
        }.getOrDefault(emptyList())
    }

    fun saveBuilds(context: Context, builds: List<BuiltApkInfo>) {
        val arr = JSONArray()
        for (item in builds) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("fileName", item.fileName)
                    put("appName", item.appName)
                    put("packageName", item.packageName)
                    put("versionName", item.versionName)
                    put("versionCode", item.versionCode)
                    put("filePath", item.filePath)
                    put("sizeBytes", item.sizeBytes)
                    put("assetCount", item.assetCount)
                    put("createdAtMillis", item.createdAtMillis)
                    put("sha256Fingerprint", item.sha256Fingerprint)
                    put("downloadedToPublicDownloads", item.downloadedToPublicDownloads)
                    put("publicDisplayPath", item.publicDisplayPath ?: "")
                }
            )
        }
        File(context.filesDir, INDEX_FILE).writeText(arr.toString())
    }
}
