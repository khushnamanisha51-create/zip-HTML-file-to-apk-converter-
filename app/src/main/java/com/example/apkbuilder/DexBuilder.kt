package com.example.apkbuilder

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.Adler32

/**
 * Generates a minimal, spec-compliant Dalvik Executable (classes.dex, DEX 035)
 * containing com.web2apk.runtime.WebHostActivity configured with the user's options.
 */
object DexBuilder {

    const val ACTIVITY_CLASS_NAME = "com.web2apk.runtime.WebHostActivity"
    private const val ACTIVITY_DESCRIPTOR = "Lcom/web2apk/runtime/WebHostActivity;"

    private const val ACC_PUBLIC = 0x0001
    private const val ACC_PRIVATE = 0x0002
    private const val ACC_PROTECTED = 0x0004
    private const val ACC_CONSTRUCTOR = 0x10000

    private data class ProtoKey(val returnType: String, val params: List<String>)
    private data class FieldKey(val owner: String, val name: String, val type: String)
    private data class MethodKey(val owner: String, val name: String, val returnType: String, val params: List<String>)

    fun buildWebHostDex(config: ApkBuildConfig, entryFile: String): ByteArray {
        val cleanEntry = entryFile.trimStart('/')
        val entryUrl = "file:///android_asset/www/$cleanEntry"

        val stringSet = linkedSetOf<String>()
        val typeSet = linkedSetOf<String>()
        val protoSet = linkedSetOf<ProtoKey>()
        val fieldSet = linkedSetOf<FieldKey>()
        val methodSet = linkedSetOf<MethodKey>()

        fun addType(desc: String) {
            typeSet.add(desc)
            stringSet.add(desc)
        }

        fun shortyFor(ret: String, params: List<String>): String {
            fun charFor(t: String): Char = when {
                t == "V" -> 'V'
                t == "Z" -> 'Z'
                t == "B" -> 'B'
                t == "S" -> 'S'
                t == "C" -> 'C'
                t == "I" -> 'I'
                t == "J" -> 'J'
                t == "F" -> 'F'
                t == "D" -> 'D'
                else -> 'L'
            }
            return buildString {
                append(charFor(ret))
                params.forEach { append(charFor(it)) }
            }
        }

        fun addProto(ret: String, params: List<String>): ProtoKey {
            addType(ret)
            params.forEach { addType(it) }
            val shorty = shortyFor(ret, params)
            stringSet.add(shorty)
            return ProtoKey(ret, params).also { protoSet.add(it) }
        }

        fun addField(owner: String, name: String, type: String): FieldKey {
            addType(owner)
            addType(type)
            stringSet.add(name)
            return FieldKey(owner, name, type).also { fieldSet.add(it) }
        }

        fun addMethod(owner: String, name: String, ret: String, vararg params: String): MethodKey {
            val pList = params.toList()
            addType(owner)
            addProto(ret, pList)
            stringSet.add(name)
            return MethodKey(owner, name, ret, pList).also { methodSet.add(it) }
        }

        stringSet.add(entryUrl)
        addType("Ljava/lang/Object;")

        val fWebView = addField(ACTIVITY_DESCRIPTOR, "webView", "Landroid/webkit/WebView;")

        val mSelfInit = addMethod(ACTIVITY_DESCRIPTOR, "<init>", "V")
        val mSelfOnCreate = addMethod(ACTIVITY_DESCRIPTOR, "onCreate", "V", "Landroid/os/Bundle;")
        val mSelfOnBackPressed = addMethod(ACTIVITY_DESCRIPTOR, "onBackPressed", "V")

        val mSuperInit = addMethod("Landroid/app/Activity;", "<init>", "V")
        val mSuperOnCreate = addMethod("Landroid/app/Activity;", "onCreate", "V", "Landroid/os/Bundle;")
        val mSuperOnBackPressed = addMethod("Landroid/app/Activity;", "onBackPressed", "V")
        val mSetContentView = addMethod("Landroid/app/Activity;", "setContentView", "V", "Landroid/view/View;")
        val mRequestWindowFeature = addMethod("Landroid/app/Activity;", "requestWindowFeature", "Z", "I")
        val mGetWindow = addMethod("Landroid/app/Activity;", "getWindow", "Landroid/view/Window;")
        val mWindowSetFlags = addMethod("Landroid/view/Window;", "setFlags", "V", "I", "I")

        val mWebViewInit = addMethod("Landroid/webkit/WebView;", "<init>", "V", "Landroid/content/Context;")
        val mGetSettings = addMethod("Landroid/webkit/WebView;", "getSettings", "Landroid/webkit/WebSettings;")
        val mSetWebViewClient = addMethod("Landroid/webkit/WebView;", "setWebViewClient", "V", "Landroid/webkit/WebViewClient;")
        val mSetWebChromeClient = addMethod("Landroid/webkit/WebView;", "setWebChromeClient", "V", "Landroid/webkit/WebChromeClient;")
        val mLoadUrl = addMethod("Landroid/webkit/WebView;", "loadUrl", "V", "Ljava/lang/String;")
        val mCanGoBack = addMethod("Landroid/webkit/WebView;", "canGoBack", "Z")
        val mGoBack = addMethod("Landroid/webkit/WebView;", "goBack", "V")

        val mWebViewClientInit = addMethod("Landroid/webkit/WebViewClient;", "<init>", "V")
        val mWebChromeClientInit = addMethod("Landroid/webkit/WebChromeClient;", "<init>", "V")

        val mSetJs = addMethod("Landroid/webkit/WebSettings;", "setJavaScriptEnabled", "V", "Z")
        val mSetDom = addMethod("Landroid/webkit/WebSettings;", "setDomStorageEnabled", "V", "Z")
        val mSetFileAccess = addMethod("Landroid/webkit/WebSettings;", "setAllowFileAccess", "V", "Z")
        val mSetFileAccessUrls = addMethod("Landroid/webkit/WebSettings;", "setAllowFileAccessFromFileURLs", "V", "Z")
        val mSetUniversalAccess = addMethod("Landroid/webkit/WebSettings;", "setAllowUniversalAccessFromFileURLs", "V", "Z")
        val mSetBuiltInZoom = addMethod("Landroid/webkit/WebSettings;", "setBuiltInZoomControls", "V", "Z")
        val mSetDisplayZoom = addMethod("Landroid/webkit/WebSettings;", "setDisplayZoomControls", "V", "Z")

        // Sort tables according to DEX 035 specification
        val sortedStrings = stringSet.sortedWith { a, b -> a.compareTo(b) }
        val strIdx = sortedStrings.withIndex().associate { it.value to it.index }

        val sortedTypes = typeSet.sortedBy { strIdx.getValue(it) }
        val typeIdx = sortedTypes.withIndex().associate { it.value to it.index }

        val sortedProtos = protoSet.sortedWith(Comparator { a, b ->
            val retCmp = typeIdx.getValue(a.returnType).compareTo(typeIdx.getValue(b.returnType))
            if (retCmp != 0) return@Comparator retCmp
            val minLen = minOf(a.params.size, b.params.size)
            for (i in 0 until minLen) {
                val pCmp = typeIdx.getValue(a.params[i]).compareTo(typeIdx.getValue(b.params[i]))
                if (pCmp != 0) return@Comparator pCmp
            }
            a.params.size.compareTo(b.params.size)
        })
        val protoIdx = sortedProtos.withIndex().associate { it.value to it.index }

        val sortedFields = fieldSet.sortedWith(Comparator { a, b ->
            compareValuesBy(a, b,
                { typeIdx.getValue(it.owner) },
                { strIdx.getValue(it.name) },
                { typeIdx.getValue(it.type) }
            )
        })
        val fieldIdx = sortedFields.withIndex().associate { it.value to it.index }

        val sortedMethods = methodSet.sortedWith(Comparator { a, b ->
            compareValuesBy(a, b,
                { typeIdx.getValue(it.owner) },
                { strIdx.getValue(it.name) },
                { protoIdx.getValue(ProtoKey(it.returnType, it.params)) }
            )
        })
        val methIdx = sortedMethods.withIndex().associate { it.value to it.index }

        // Build code_items
        fun insn10x(op: Int): Short = (op and 0xFF).toShort()
        fun insn11x(op: Int, vA: Int): Short = ((op and 0xFF) or ((vA and 0xFF) shl 8)).toShort()
        fun insn11n(op: Int, vA: Int, litB: Int): Short =
            ((op and 0xFF) or ((vA and 0xF) shl 8) or ((litB and 0xF) shl 12)).toShort()
        fun insn21s(op: Int, vA: Int, litB: Int): List<Short> =
            listOf(((op and 0xFF) or ((vA and 0xFF) shl 8)).toShort(), litB.toShort())
        fun insn21c(op: Int, vA: Int, idxB: Int): List<Short> =
            listOf(((op and 0xFF) or ((vA and 0xFF) shl 8)).toShort(), idxB.toShort())
        fun insn21t(op: Int, vA: Int, offB: Int): List<Short> =
            listOf(((op and 0xFF) or ((vA and 0xFF) shl 8)).toShort(), offB.toShort())
        fun insn22c(op: Int, vA: Int, vB: Int, idxC: Int): List<Short> =
            listOf(((op and 0xFF) or ((vA and 0xF) shl 8) or ((vB and 0xF) shl 12)).toShort(), idxC.toShort())
        fun insn35c(op: Int, meth: MethodKey, vararg regs: Int): List<Short> {
            val count = regs.size
            val c = if (count > 0) regs[0] else 0
            val d = if (count > 1) regs[1] else 0
            val e = if (count > 2) regs[2] else 0
            val f = if (count > 3) regs[3] else 0
            val g = if (count > 4) regs[4] else 0
            val u0 = (op and 0xFF) or ((g and 0xF) shl 8) or ((count and 0xF) shl 12)
            val u1 = methIdx.getValue(meth)
            val u2 = (c and 0xF) or ((d and 0xF) shl 4) or ((e and 0xF) shl 8) or ((f and 0xF) shl 12)
            return listOf(u0.toShort(), u1.toShort(), u2.toShort())
        }

        // 1) <init>()V
        val initInsns = buildList<Short> {
            addAll(insn35c(0x70, mSuperInit, 0))
            add(insn10x(0x0e)) // return-void
        }

        // 2) onCreate(Bundle)V: registers=6, ins=2, outs=3 -> v4=this, v5=bundle
        val onCreateInsns = buildList<Short> {
            if (config.fullscreen) {
                add(insn11n(0x12, 0, 1))
                addAll(insn35c(0x6e, mRequestWindowFeature, 4, 0))
            }
            addAll(insn35c(0x6f, mSuperOnCreate, 4, 5)) // invoke-super
            if (config.fullscreen) {
                addAll(insn35c(0x6e, mGetWindow, 4))
                add(insn11x(0x0c, 0)) // move-result-object v0
                addAll(insn21s(0x13, 1, 1024)) // FLAG_FULLSCREEN
                addAll(insn35c(0x6e, mWindowSetFlags, 0, 1, 1))
            }
            // WebView v0 = new WebView(this)
            addAll(insn21c(0x22, 0, typeIdx.getValue("Landroid/webkit/WebView;")))
            addAll(insn35c(0x70, mWebViewInit, 0, 4))
            // this.webView = v0
            addAll(insn22c(0x5b, 0, 4, fieldIdx.getValue(fWebView)))
            // WebSettings v1 = v0.getSettings()
            addAll(insn35c(0x6e, mGetSettings, 0))
            add(insn11x(0x0c, 1))

            add(insn11n(0x12, 2, if (config.enableJavaScript) 1 else 0))
            addAll(insn35c(0x6e, mSetJs, 1, 2))

            add(insn11n(0x12, 2, if (config.enableDomStorage) 1 else 0))
            addAll(insn35c(0x6e, mSetDom, 1, 2))

            add(insn11n(0x12, 2, 1))
            addAll(insn35c(0x6e, mSetFileAccess, 1, 2))
            addAll(insn35c(0x6e, mSetFileAccessUrls, 1, 2))
            addAll(insn35c(0x6e, mSetUniversalAccess, 1, 2))

            add(insn11n(0x12, 2, if (config.enableZoom) 1 else 0))
            addAll(insn35c(0x6e, mSetBuiltInZoom, 1, 2))

            add(insn11n(0x12, 2, 0))
            addAll(insn35c(0x6e, mSetDisplayZoom, 1, 2))

            // v0.setWebViewClient(new WebViewClient())
            addAll(insn21c(0x22, 1, typeIdx.getValue("Landroid/webkit/WebViewClient;")))
            addAll(insn35c(0x70, mWebViewClientInit, 1))
            addAll(insn35c(0x6e, mSetWebViewClient, 0, 1))

            // v0.setWebChromeClient(new WebChromeClient())
            addAll(insn21c(0x22, 1, typeIdx.getValue("Landroid/webkit/WebChromeClient;")))
            addAll(insn35c(0x70, mWebChromeClientInit, 1))
            addAll(insn35c(0x6e, mSetWebChromeClient, 0, 1))

            // v0.loadUrl(entryUrl)
            addAll(insn21c(0x1a, 1, strIdx.getValue(entryUrl)))
            addAll(insn35c(0x6e, mLoadUrl, 0, 1))

            // this.setContentView(v0)
            addAll(insn35c(0x6e, mSetContentView, 4, 0))
            add(insn10x(0x0e)) // return-void
        }

        // 3) onBackPressed()V: registers=3, ins=1, outs=1 -> v2=this
        // Layout:
        // [0..1]: iget-object v0, v2, webView (2 units)
        // [2..3]: if-eqz v0, +10 (to index 12) (2 units)
        // [4..6]: invoke-virtual {v0}, canGoBack (3 units)
        // [7]: move-result v1 (1 unit)
        // [8..9]: if-eqz v1, +4 (to index 12) (2 units)
        // [10..12]:Wait: let's compute exact offsets!
        // Let's write symbolically:
        // 0: iget-object (2) -> pos=2
        // 2: if-eqz v0, -> target=14 (offset = 14 - 2 = +12) -> pos=4
        // 4: invoke-virtual canGoBack (3) -> pos=7
        // 7: move-result v1 (1) -> pos=8
        // 8: if-eqz v1, -> target=14 (offset = 14 - 8 = +6) -> pos=10
        // 10: invoke-virtual goBack (3) -> pos=13
        // 13: return-void (1) -> pos=14
        // 14: invoke-super onBackPressed (3) -> pos=17
        // 17: return-void (1) -> pos=18
        val onBackInsns = buildList<Short> {
            addAll(insn22c(0x54, 0, 2, fieldIdx.getValue(fWebView))) // 0..1
            addAll(insn21t(0x38, 0, 12)) // 2..3 -> jumps to 14
            addAll(insn35c(0x6e, mCanGoBack, 0)) // 4..6
            add(insn11x(0x0a, 1)) // 7
            addAll(insn21t(0x38, 1, 6)) // 8..9 -> jumps to 14
            addAll(insn35c(0x6e, mGoBack, 0)) // 10..12
            add(insn10x(0x0e)) // 13
            addAll(insn35c(0x6f, mSuperOnBackPressed, 2)) // 14..16
            add(insn10x(0x0e)) // 17
        }

        // Fixed header & table sizes
        val headerSize = 112
        val stringIdsOff = headerSize
        val typeIdsOff = stringIdsOff + sortedStrings.size * 4
        val protoIdsOff = typeIdsOff + sortedTypes.size * 4
        val fieldIdsOff = protoIdsOff + sortedProtos.size * 12
        val methodIdsOff = fieldIdsOff + sortedFields.size * 8
        val classDefsOff = methodIdsOff + sortedMethods.size * 8
        val dataOff = align4(classDefsOff + 32) // 1 class_def = 32 bytes

        val dataStream = ByteArrayOutputStream()
        fun dataPos(): Int = dataOff + dataStream.size()
        fun alignData4() {
            while ((dataOff + dataStream.size()) % 4 != 0) {
                dataStream.write(0)
            }
        }

        // Map entries tracker
        data class MapEntry(val type: Int, val size: Int, val offset: Int)
        val mapEntries = mutableListOf<MapEntry>()
        mapEntries.add(MapEntry(0x0000, 1, 0)) // header
        mapEntries.add(MapEntry(0x0001, sortedStrings.size, stringIdsOff))
        mapEntries.add(MapEntry(0x0002, sortedTypes.size, typeIdsOff))
        mapEntries.add(MapEntry(0x0003, sortedProtos.size, protoIdsOff))
        if (sortedFields.isNotEmpty()) mapEntries.add(MapEntry(0x0004, sortedFields.size, fieldIdsOff))
        mapEntries.add(MapEntry(0x0005, sortedMethods.size, methodIdsOff))
        mapEntries.add(MapEntry(0x0006, 1, classDefsOff))

        // 1. Write type_list items for protos with parameters
        val protoParamOffsets = mutableMapOf<ProtoKey, Int>()
        val nonEmptyProtos = sortedProtos.filter { it.params.isNotEmpty() }
        if (nonEmptyProtos.isNotEmpty()) {
            alignData4()
            val firstTypeListOff = dataPos()
            for (proto in nonEmptyProtos) {
                alignData4()
                protoParamOffsets[proto] = dataPos()
                val buf = ByteBuffer.allocate(4 + proto.params.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                buf.putInt(proto.params.size)
                for (p in proto.params) {
                    buf.putShort(typeIdx.getValue(p).toShort())
                }
                dataStream.write(buf.array())
            }
            mapEntries.add(MapEntry(0x1001, nonEmptyProtos.size, firstTypeListOff))
        }

        // 2. Write code_item items
        fun writeCodeItem(regs: Int, ins: Int, outs: Int, insns: List<Short>): Int {
            alignData4()
            val off = dataPos()
            val buf = ByteBuffer.allocate(16 + insns.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            buf.putShort(regs.toShort())
            buf.putShort(ins.toShort())
            buf.putShort(outs.toShort())
            buf.putShort(0) // tries_size
            buf.putInt(0) // debug_info_off
            buf.putInt(insns.size)
            for (s in insns) {
                buf.putShort(s)
            }
            dataStream.write(buf.array())
            return off
        }

        alignData4()
        val firstCodeOff = dataPos()
        val initCodeOff = writeCodeItem(1, 1, 1, initInsns)
        val onCreateCodeOff = writeCodeItem(6, 2, 3, onCreateInsns)
        val onBackCodeOff = writeCodeItem(3, 1, 1, onBackInsns)
        mapEntries.add(MapEntry(0x2001, 3, firstCodeOff))

        // 3. Write class_data_item
        val classDataOff = dataPos()
        val classDataBuf = ByteArrayOutputStream()
        writeUleb128(classDataBuf, 0) // static_fields_size
        writeUleb128(classDataBuf, 1) // instance_fields_size
        writeUleb128(classDataBuf, 1) // direct_methods_size (<init>)
        writeUleb128(classDataBuf, 2) // virtual_methods_size (onBackPressed, onCreate)

        // instance field: webView
        writeUleb128(classDataBuf, fieldIdx.getValue(fWebView))
        writeUleb128(classDataBuf, ACC_PRIVATE)

        // direct method: <init>
        writeUleb128(classDataBuf, methIdx.getValue(mSelfInit))
        writeUleb128(classDataBuf, ACC_PUBLIC or ACC_CONSTRUCTOR)
        writeUleb128(classDataBuf, initCodeOff)

        // virtual methods MUST be sorted by method_idx!
        val virtualMethods = listOf(
            Triple(methIdx.getValue(mSelfOnCreate), ACC_PROTECTED, onCreateCodeOff),
            Triple(methIdx.getValue(mSelfOnBackPressed), ACC_PUBLIC, onBackCodeOff)
        ).sortedBy { it.first }

        var prevMethIdx = 0
        for ((idx, access, codeOff) in virtualMethods) {
            writeUleb128(classDataBuf, idx - prevMethIdx)
            writeUleb128(classDataBuf, access)
            writeUleb128(classDataBuf, codeOff)
            prevMethIdx = idx
        }
        dataStream.write(classDataBuf.toByteArray())
        mapEntries.add(MapEntry(0x2000, 1, classDataOff))

        // 4. Write string_data_item items
        val stringDataOffsets = IntArray(sortedStrings.size)
        val firstStrDataOff = dataPos()
        for ((i, s) in sortedStrings.withIndex()) {
            stringDataOffsets[i] = dataPos()
            writeUleb128(dataStream, s.length)
            writeMutf8(dataStream, s)
            dataStream.write(0)
        }
        mapEntries.add(MapEntry(0x2002, sortedStrings.size, firstStrDataOff))

        // 5. Write map_list
        alignData4()
        val mapOff = dataPos()
        mapEntries.add(MapEntry(0x1000, 1, mapOff))
        val orderedMap = mapEntries.sortedBy { it.offset }
        val mapBuf = ByteBuffer.allocate(4 + orderedMap.size * 12).order(ByteOrder.LITTLE_ENDIAN)
        mapBuf.putInt(orderedMap.size)
        for (entry in orderedMap) {
            mapBuf.putShort(entry.type.toShort())
            mapBuf.putShort(0)
            mapBuf.putInt(entry.size)
            mapBuf.putInt(entry.offset)
        }
        dataStream.write(mapBuf.array())

        val dataBytes = dataStream.toByteArray()
        val fileSize = dataOff + dataBytes.size
        val dataSize = fileSize - dataOff

        val dex = ByteBuffer.allocate(fileSize).order(ByteOrder.LITTLE_ENDIAN)

        // Header (112 bytes)
        dex.put(byteArrayOf(0x64, 0x65, 0x78, 0x0a, 0x30, 0x33, 0x35, 0x00)) // dex\n035\0
        dex.putInt(0) // checksum placeholder
        dex.put(ByteArray(20)) // SHA-1 signature placeholder
        dex.putInt(fileSize)
        dex.putInt(headerSize)
        dex.putInt(0x12345678) // endian_tag
        dex.putInt(0) // link_size
        dex.putInt(0) // link_off
        dex.putInt(mapOff)
        dex.putInt(sortedStrings.size)
        dex.putInt(stringIdsOff)
        dex.putInt(sortedTypes.size)
        dex.putInt(typeIdsOff)
        dex.putInt(sortedProtos.size)
        dex.putInt(protoIdsOff)
        dex.putInt(sortedFields.size)
        dex.putInt(if (sortedFields.isEmpty()) 0 else fieldIdsOff)
        dex.putInt(sortedMethods.size)
        dex.putInt(methodIdsOff)
        dex.putInt(1) // class_defs_size
        dex.putInt(classDefsOff)
        dex.putInt(dataSize)
        dex.putInt(dataOff)

        // string_ids
        for (off in stringDataOffsets) dex.putInt(off)

        // type_ids
        for (t in sortedTypes) dex.putInt(strIdx.getValue(t))

        // proto_ids
        for (p in sortedProtos) {
            val shorty = shortyFor(p.returnType, p.params)
            dex.putInt(strIdx.getValue(shorty))
            dex.putInt(typeIdx.getValue(p.returnType))
            dex.putInt(protoParamOffsets[p] ?: 0)
        }

        // field_ids
        for (f in sortedFields) {
            dex.putShort(typeIdx.getValue(f.owner).toShort())
            dex.putShort(typeIdx.getValue(f.type).toShort())
            dex.putInt(strIdx.getValue(f.name))
        }

        // method_ids
        for (m in sortedMethods) {
            dex.putShort(typeIdx.getValue(m.owner).toShort())
            dex.putShort(protoIdx.getValue(ProtoKey(m.returnType, m.params)).toShort())
            dex.putInt(strIdx.getValue(m.name))
        }

        // class_def for WebHostActivity
        dex.putInt(typeIdx.getValue(ACTIVITY_DESCRIPTOR))
        dex.putInt(ACC_PUBLIC)
        dex.putInt(typeIdx.getValue("Landroid/app/Activity;"))
        dex.putInt(0) // interfaces_off
        dex.putInt(-1) // source_file_idx (NO_INDEX)
        dex.putInt(0) // annotations_off
        dex.putInt(classDataOff)
        dex.putInt(0) // static_values_off

        // Pad between class_defs and dataOff
        while (dex.position() < dataOff) {
            dex.put(0)
        }
        dex.put(dataBytes)

        val result = dex.array()

        // Compute SHA-1 signature over bytes [32..fileSize)
        val sha1 = MessageDigest.getInstance("SHA-1")
        sha1.update(result, 32, result.size - 32)
        val sig = sha1.digest()
        System.arraycopy(sig, 0, result, 12, 20)

        // Compute Adler32 checksum over bytes [12..fileSize)
        val adler = Adler32()
        adler.update(result, 12, result.size - 12)
        val sum = adler.value.toInt()
        ByteBuffer.wrap(result, 8, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(sum)

        return result
    }

    private fun align4(v: Int): Int = (v + 3) and 3.inv()

    private fun writeUleb128(out: ByteArrayOutputStream, value: Int) {
        var v = value
        while (true) {
            val b = v and 0x7F
            v = v ushr 7
            if (v == 0) {
                out.write(b)
                break
            } else {
                out.write(b or 0x80)
            }
        }
    }

    private fun writeMutf8(out: ByteArrayOutputStream, s: String) {
        for (ch in s) {
            val c = ch.code
            if (c in 1..0x7F) {
                out.write(c)
            } else if (c <= 0x7FF) {
                out.write(0xC0 or (0x1F and (c ushr 6)))
                out.write(0x80 or (0x3F and c))
            } else {
                out.write(0xE0 or (0x0F and (c ushr 12)))
                out.write(0x80 or (0x3F and (c ushr 6)))
                out.write(0x80 or (0x3F and c))
            }
        }
    }
}
