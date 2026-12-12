package com.example.apkbuilder

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Encodes a valid Android Binary XML (AXML) AndroidManifest.xml.
 */
object AxmlEncoder {

    private const val CHUNK_AXML_FILE = 0x0003
    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_RESOURCE_IDS = 0x0180
    private const val CHUNK_START_NAMESPACE = 0x0100
    private const val CHUNK_END_NAMESPACE = 0x0101
    private const val CHUNK_START_TAG = 0x0102
    private const val CHUNK_END_TAG = 0x0103

    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val ANDROID_PREFIX = "android"

    // Must remain aligned 1:1 with the first N strings in the string pool
    private val ANDROID_ATTRS = listOf(
        "versionCode" to 0x0101021b,
        "versionName" to 0x0101021c,
        "minSdkVersion" to 0x0101020c,
        "targetSdkVersion" to 0x01010270,
        "name" to 0x01010003,
        "label" to 0x01010001,
        "icon" to 0x01010002,
        "exported" to 0x01010010,
        "configChanges" to 0x0101001f,
        "screenOrientation" to 0x0101001e,
        "usesCleartextTraffic" to 0x010104ec,
        "hardwareAccelerated" to 0x010102d3
    )

    private data class Attr(
        val hasAndroidNs: Boolean,
        val name: String,
        val type: Int,
        val valueData: Int
    )

    fun encodeManifest(config: ApkBuildConfig): ByteArray {
        val strings = mutableListOf<String>()
        val stringMap = linkedMapOf<String, Int>()

        fun intern(s: String): Int {
            return stringMap.getOrPut(s) {
                strings.add(s)
                strings.size - 1
            }
        }

        // Reserve indices 0..N-1 for android:* attributes with resource IDs
        ANDROID_ATTRS.forEach { (attrName, _) -> intern(attrName) }

        val nsPrefixIdx = intern(ANDROID_PREFIX)
        val nsUriIdx = intern(ANDROID_NS)

        val treeStream = ByteArrayOutputStream()
        var line = 2

        fun writeStartNamespace() {
            val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            buf.putShort(CHUNK_START_NAMESPACE.toShort())
            buf.putShort(16)
            buf.putInt(24)
            buf.putInt(line++)
            buf.putInt(-1)
            buf.putInt(nsPrefixIdx)
            buf.putInt(nsUriIdx)
            treeStream.write(buf.array())
        }

        fun writeEndNamespace() {
            val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            buf.putShort(CHUNK_END_NAMESPACE.toShort())
            buf.putShort(16)
            buf.putInt(24)
            buf.putInt(line++)
            buf.putInt(-1)
            buf.putInt(nsPrefixIdx)
            buf.putInt(nsUriIdx)
            treeStream.write(buf.array())
        }

        fun writeStartTag(tagName: String, attrs: List<Attr>) {
            val tagIdx = intern(tagName)
            val chunkSize = 36 + attrs.size * 20
            val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
            buf.putShort(CHUNK_START_TAG.toShort())
            buf.putShort(16)
            buf.putInt(chunkSize)
            buf.putInt(line++)
            buf.putInt(-1)
            buf.putInt(-1) // element namespace
            buf.putInt(tagIdx)
            buf.putShort(20) // attributeStart
            buf.putShort(20) // attributeSize
            buf.putShort(attrs.size.toShort())
            buf.putShort(0) // idIndex
            buf.putShort(0) // classIndex
            buf.putShort(0) // styleIndex

            for (attr in attrs) {
                val ns = if (attr.hasAndroidNs) nsUriIdx else -1
                val nameIdx = intern(attr.name)
                val rawValue = if (attr.type == TYPE_STRING) attr.valueData else -1
                buf.putInt(ns)
                buf.putInt(nameIdx)
                buf.putInt(rawValue)
                buf.putShort(8)
                buf.put(0)
                buf.put(attr.type.toByte())
                buf.putInt(attr.valueData)
            }
            treeStream.write(buf.array())
        }

        fun writeEndTag(tagName: String) {
            val tagIdx = intern(tagName)
            val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            buf.putShort(CHUNK_END_TAG.toShort())
            buf.putShort(16)
            buf.putInt(24)
            buf.putInt(line++)
            buf.putInt(-1)
            buf.putInt(-1)
            buf.putInt(tagIdx)
            treeStream.write(buf.array())
        }

        writeStartNamespace()

        // <manifest>
        writeStartTag(
            "manifest",
            listOf(
                Attr(true, "versionCode", TYPE_INT_DEC, config.versionCode),
                Attr(true, "versionName", TYPE_STRING, intern(config.versionName)),
                Attr(false, "package", TYPE_STRING, intern(config.packageName))
            )
        )

        // <uses-sdk />
        writeStartTag(
            "uses-sdk",
            listOf(
                Attr(true, "minSdkVersion", TYPE_INT_DEC, 24),
                Attr(true, "targetSdkVersion", TYPE_INT_DEC, 34)
            )
        )
        writeEndTag("uses-sdk")

        // <uses-permission android:name="android.permission.INTERNET" />
        writeStartTag(
            "uses-permission",
            listOf(
                Attr(true, "name", TYPE_STRING, intern("android.permission.INTERNET"))
            )
        )
        writeEndTag("uses-permission")

        // <application>
        writeStartTag(
            "application",
            listOf(
                Attr(true, "label", TYPE_REFERENCE, ArscEncoder.RES_STRING_APP_NAME),
                Attr(true, "icon", TYPE_REFERENCE, ArscEncoder.RES_DRAWABLE_LAUNCHER),
                Attr(true, "hardwareAccelerated", TYPE_INT_BOOLEAN, -1),
                Attr(true, "usesCleartextTraffic", TYPE_INT_BOOLEAN, -1)
            )
        )

        // <activity>
        val activityAttrs = mutableListOf(
            Attr(true, "name", TYPE_STRING, intern(DexBuilder.ACTIVITY_CLASS_NAME)),
            Attr(true, "label", TYPE_REFERENCE, ArscEncoder.RES_STRING_APP_NAME),
            Attr(true, "exported", TYPE_INT_BOOLEAN, -1),
            Attr(true, "configChanges", TYPE_INT_HEX, 0x0480) // orientation | screenSize
        )
        if (config.orientation != ScreenOrientation.AUTO) {
            activityAttrs.add(
                Attr(true, "screenOrientation", TYPE_INT_DEC, config.orientation.manifestValue)
            )
        }
        writeStartTag("activity", activityAttrs)

        // <intent-filter>
        writeStartTag("intent-filter", emptyList())
        writeStartTag(
            "action",
            listOf(Attr(true, "name", TYPE_STRING, intern("android.intent.action.MAIN")))
        )
        writeEndTag("action")
        writeStartTag(
            "category",
            listOf(Attr(true, "name", TYPE_STRING, intern("android.intent.category.LAUNCHER")))
        )
        writeEndTag("category")
        writeEndTag("intent-filter")

        writeEndTag("activity")
        writeEndTag("application")
        writeEndTag("manifest")
        writeEndNamespace()

        val stringPoolChunk = encodeStringPoolUtf16(strings)
        val resourceIdsChunk = encodeResourceIds(ANDROID_ATTRS.map { it.second })
        val treeBytes = treeStream.toByteArray()

        val totalSize = 8 + stringPoolChunk.size + resourceIdsChunk.size + treeBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(CHUNK_AXML_FILE.toShort())
        out.putShort(8)
        out.putInt(totalSize)
        out.put(stringPoolChunk)
        out.put(resourceIdsChunk)
        out.put(treeBytes)
        return out.array()
    }

    internal fun encodeStringPoolUtf16(strings: List<String>): ByteArray {
        val offsets = IntArray(strings.size)
        val dataStream = ByteArrayOutputStream()
        for ((index, str) in strings.withIndex()) {
            offsets[index] = dataStream.size()
            val utf16 = str.toByteArray(StandardCharsets.UTF_16LE)
            val charLen = str.length
            // Length prefix (uint16)
            dataStream.write(charLen and 0xFF)
            dataStream.write((charLen ushr 8) and 0xFF)
            dataStream.write(utf16)
            // Null terminator (2 bytes)
            dataStream.write(0)
            dataStream.write(0)
        }
        // Pad to 4-byte boundary
        while (dataStream.size() % 4 != 0) {
            dataStream.write(0)
        }
        val stringBytes = dataStream.toByteArray()
        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val chunkSize = stringsStart + stringBytes.size

        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_STRING_POOL.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(0) // flags = UTF-16
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        for (offset in offsets) {
            buf.putInt(offset)
        }
        buf.put(stringBytes)
        return buf.array()
    }

    private fun encodeResourceIds(ids: List<Int>): ByteArray {
        val chunkSize = 8 + ids.size * 4
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_RESOURCE_IDS.toShort())
        buf.putShort(8)
        buf.putInt(chunkSize)
        for (id in ids) {
            buf.putInt(id)
        }
        return buf.array()
    }
}
