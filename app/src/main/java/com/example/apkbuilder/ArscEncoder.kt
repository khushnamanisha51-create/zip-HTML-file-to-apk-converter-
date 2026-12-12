package com.example.apkbuilder

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Encodes a minimal, valid Android resources.arsc table containing:
 *  - @drawable/ic_launcher (0x7f010000) -> "res/drawable/ic_launcher.png"
 *  - @string/app_name      (0x7f020000) -> <user's appName>
 */
object ArscEncoder {

    const val RES_DRAWABLE_LAUNCHER = 0x7f010000
    const val RES_STRING_APP_NAME = 0x7f020000
    const val ICON_ASSET_PATH = "res/drawable/ic_launcher.png"

    private const val CHUNK_TABLE = 0x0002
    private const val CHUNK_PACKAGE = 0x0200
    private const val CHUNK_TYPE = 0x0201
    private const val CHUNK_TYPE_SPEC = 0x0202

    private const val TYPE_STRING = 0x03

    fun encode(packageName: String, appName: String): ByteArray {
        val globalPool = AxmlEncoder.encodeStringPoolUtf16(
            listOf(ICON_ASSET_PATH, appName)
        )
        val typeStringsPool = AxmlEncoder.encodeStringPoolUtf16(
            listOf("drawable", "string")
        )
        val keyStringsPool = AxmlEncoder.encodeStringPoolUtf16(
            listOf("ic_launcher", "app_name")
        )

        val drawableSpec = encodeTypeSpec(typeId = 1)
        val drawableType = encodeSingleEntryType(typeId = 1, keyIndex = 0, globalStringIndex = 0)
        val stringSpec = encodeTypeSpec(typeId = 2)
        val stringType = encodeSingleEntryType(typeId = 2, keyIndex = 1, globalStringIndex = 1)

        val pkgHeaderSize = 288
        val pkgBodySize = typeStringsPool.size + keyStringsPool.size +
            drawableSpec.size + drawableType.size +
            stringSpec.size + stringType.size
        val pkgSize = pkgHeaderSize + pkgBodySize

        val pkgBuf = ByteBuffer.allocate(pkgSize).order(ByteOrder.LITTLE_ENDIAN)
        pkgBuf.putShort(CHUNK_PACKAGE.toShort())
        pkgBuf.putShort(pkgHeaderSize.toShort())
        pkgBuf.putInt(pkgSize)
        pkgBuf.putInt(0x7f) // Package ID

        // 128 UTF-16LE chars (256 bytes) for package name
        val pkgNameBytes = ByteArray(256)
        val rawPkg = packageName.take(127).toByteArray(StandardCharsets.UTF_16LE)
        System.arraycopy(rawPkg, 0, pkgNameBytes, 0, minOf(rawPkg.size, 254))
        pkgBuf.put(pkgNameBytes)

        pkgBuf.putInt(pkgHeaderSize) // typeStrings offset
        pkgBuf.putInt(2) // lastPublicType
        pkgBuf.putInt(pkgHeaderSize + typeStringsPool.size) // keyStrings offset
        pkgBuf.putInt(2) // lastPublicKey
        pkgBuf.putInt(0) // typeIdOffset

        pkgBuf.put(typeStringsPool)
        pkgBuf.put(keyStringsPool)
        pkgBuf.put(drawableSpec)
        pkgBuf.put(drawableType)
        pkgBuf.put(stringSpec)
        pkgBuf.put(stringType)

        val packageChunk = pkgBuf.array()
        val totalSize = 12 + globalPool.size + packageChunk.size

        val tableBuf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        tableBuf.putShort(CHUNK_TABLE.toShort())
        tableBuf.putShort(12)
        tableBuf.putInt(totalSize)
        tableBuf.putInt(1) // packageCount
        tableBuf.put(globalPool)
        tableBuf.put(packageChunk)
        return tableBuf.array()
    }

    private fun encodeTypeSpec(typeId: Int): ByteArray {
        val buf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_TYPE_SPEC.toShort())
        buf.putShort(16)
        buf.putInt(20)
        buf.put(typeId.toByte())
        buf.put(0) // res0
        buf.putShort(0) // res1
        buf.putInt(1) // entryCount
        buf.putInt(0) // entry flags[0]
        return buf.array()
    }

    private fun encodeSingleEntryType(
        typeId: Int,
        keyIndex: Int,
        globalStringIndex: Int
    ): ByteArray {
        val headerSize = 84
        val entriesStart = headerSize + 4
        val totalSize = entriesStart + 16
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_TYPE.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(totalSize)
        buf.put(typeId.toByte())
        buf.put(0) // res0
        buf.putShort(0) // res1
        buf.putInt(1) // entryCount
        buf.putInt(entriesStart)

        // ResTable_config (64 bytes): size = 64, default config = 0
        buf.putInt(64)
        for (i in 0 until 60) {
            buf.put(0)
        }

        // entry offset[0] = 0
        buf.putInt(0)

        // ResTable_entry (8 bytes)
        buf.putShort(8) // size
        buf.putShort(0) // flags
        buf.putInt(keyIndex)

        // Res_value (8 bytes)
        buf.putShort(8) // size
        buf.put(0) // res0
        buf.put(TYPE_STRING.toByte())
        buf.putInt(globalStringIndex)

        return buf.array()
    }
}
