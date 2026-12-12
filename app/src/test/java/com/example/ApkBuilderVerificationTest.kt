package com.example

import com.example.apkbuilder.ApkBuildConfig
import com.example.apkbuilder.ApkSigner
import com.example.apkbuilder.ArscEncoder
import com.example.apkbuilder.AxmlEncoder
import com.example.apkbuilder.DexBuilder
import com.example.apkbuilder.ScreenOrientation
import com.example.apkbuilder.WebSourceExtractor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.jar.JarInputStream
import java.util.zip.Adler32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ApkBuilderVerificationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `zip extraction strips single root folder and detects index html`() {
        val html = "<html><head><title>Arcade Zone</title></head><body><h1>Hi</h1></body></html>"
        val css = "body { background: #000; }"
        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("__MACOSX/._index.html"))
                zos.write(byteArrayOf(1, 2, 3))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("arcade-site/index.html"))
                zos.write(html.toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("arcade-site/css/style.css"))
                zos.write(css.toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val source = WebSourceExtractor.fromZipBytes("arcade.zip", zipBytes)
        assertEquals("index.html", source.entryFile)
        assertEquals("Arcade Zone", source.suggestedAppName)
        assertEquals(2, source.fileCount)
        assertTrue(source.assets.containsKey("css/style.css"))
    }

    @Test
    fun `html extraction sets entry file and extracts title`() {
        val html = "<!doctype html><html><head><title>My Calculator</title></head><body>42</body></html>"
        val source = WebSourceExtractor.fromHtmlBytes("calc.html", html.toByteArray())
        assertEquals("index.html", source.entryFile)
        assertEquals("My Calculator", source.suggestedAppName)
        assertEquals(1, source.fileCount)
    }

    @Test
    fun `built apk has valid axml arsc dex alignment and v1 v2 signatures`() {
        val html = "<html><head><title>Shop App</title></head><body>Hello</body></html>"
        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("index.html"))
                zos.write(html.toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("app.js"))
                zos.write("console.log('ok');".toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val source = WebSourceExtractor.fromZipBytes("shop.zip", zipBytes)
        val config = ApkBuildConfig(
            appName = "Shop App",
            packageName = "com.web2apk.shopapp",
            versionName = "2.1.0",
            versionCode = 7,
            enableJavaScript = true,
            enableDomStorage = true,
            enableZoom = true,
            fullscreen = true,
            orientation = ScreenOrientation.PORTRAIT
        )

        val entries = linkedMapOf<String, ByteArray>()
        entries["AndroidManifest.xml"] = AxmlEncoder.encodeManifest(config)
        entries["resources.arsc"] = ArscEncoder.encode(config.packageName, config.appName)
        entries["classes.dex"] = DexBuilder.buildWebHostDex(config, source.entryFile)
        // Minimal valid 1x1 PNG signature bytes
        entries[ArscEncoder.ICON_ASSET_PATH] = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        )
        source.assets.forEach { (k, v) -> entries["assets/www/$k"] = v }

        val keyDir = tempFolder.newFolder("keystore")
        val signing = ApkSigner.loadOrCreateSigningKey(keyDir)
        val apkFile = File(tempFolder.root, "shop_app.apk")
        ApkSigner.buildAndSignApk(entries, apkFile, signing)

        assertTrue(apkFile.exists())
        assertTrue(apkFile.length() > 1000)

        ZipFile(apkFile).use { zip ->
            val manifestEntry = zip.getEntry("AndroidManifest.xml")
            assertNotNull(manifestEntry)
            val manifestBytes = zip.getInputStream(manifestEntry).readBytes()
            val manifestHeader = ByteBuffer.wrap(manifestBytes).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x0003.toShort(), manifestHeader.short)
            assertEquals(0x0008.toShort(), manifestHeader.short)
            assertEquals(manifestBytes.size, manifestHeader.int)

            val arscEntry = zip.getEntry("resources.arsc")
            assertNotNull(arscEntry)
            assertEquals(ZipEntry.STORED, arscEntry.method)
            val arscBytes = zip.getInputStream(arscEntry).readBytes()
            val arscHeader = ByteBuffer.wrap(arscBytes).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x0002.toShort(), arscHeader.short)
            assertEquals(12.toShort(), arscHeader.short)
            assertEquals(arscBytes.size, arscHeader.int)

            val dexEntry = zip.getEntry("classes.dex")
            assertNotNull(dexEntry)
            val dexBytes = zip.getInputStream(dexEntry).readBytes()
            assertEquals("dex\n035\u0000", String(dexBytes, 0, 8))

            // Verify DEX file_size header matches actual byte length
            val dexHeaderSize = ByteBuffer.wrap(dexBytes, 32, 4).order(ByteOrder.LITTLE_ENDIAN).int
            assertEquals(dexBytes.size, dexHeaderSize)

            // Verify DEX SHA-1 signature & Adler32 checksum
            val expectedSha1 = MessageDigest.getInstance("SHA-1").run {
                update(dexBytes, 32, dexBytes.size - 32)
                digest()
            }
            assertArrayEquals(expectedSha1, dexBytes.copyOfRange(12, 32))

            val adler = Adler32().apply { update(dexBytes, 12, dexBytes.size - 12) }.value.toInt()
            val storedAdler = ByteBuffer.wrap(dexBytes, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
            assertEquals(adler, storedAdler)

            // Verify bundled web assets
            val bundledHtml = zip.getInputStream(zip.getEntry("assets/www/index.html")).readBytes()
            assertEquals(html, String(bundledHtml))
            val bundledJs = zip.getInputStream(zip.getEntry("assets/www/app.js")).readBytes()
            assertEquals("console.log('ok');", String(bundledJs))

            // Verify v1 signature artifacts exist
            assertNotNull(zip.getEntry("META-INF/MANIFEST.MF"))
            assertNotNull(zip.getEntry("META-INF/CERT.SF"))
            assertNotNull(zip.getEntry("META-INF/CERT.RSA"))
        }

        // Verify JarInputStream v1 signature verification passes on all entries
        JarInputStream(apkFile.inputStream(), true).use { jis ->
            var entry = jis.nextJarEntry
            var checked = 0
            while (entry != null) {
                jis.readBytes()
                if (!entry.isDirectory && !entry.name.startsWith("META-INF/")) {
                    assertNotNull("Entry ${entry.name} should have certificates", entry.certificates)
                    checked++
                }
                entry = jis.nextJarEntry
            }
            assertTrue(checked >= 6)
        }

        // Verify APK Signature Scheme v2 cryptographically (AOSP V2 verifier rules)
        val rawApk = apkFile.readBytes()
        verifyApkV2Signature(rawApk)
    }

    private fun verifyApkV2Signature(apk: ByteArray) {
        val buf = ByteBuffer.wrap(apk).order(ByteOrder.LITTLE_ENDIAN)
        // Find EoCD (no comment, 22 bytes from end)
        val eocdOff = apk.size - 22
        assertEquals(0x06054b50, buf.getInt(eocdOff))
        val cdSize = buf.getInt(eocdOff + 12)
        val cdOffset = buf.getInt(eocdOff + 16)

        // Check APK Sig Block 42 magic 16 bytes before CD
        val magicOff = cdOffset - 16
        assertEquals("APK Sig Block 42", String(apk, magicOff, 16))
        val footerSize = buf.getLong(magicOff - 8)
        val blockStart = cdOffset - 8 - footerSize.toInt()
        val headerSize = buf.getLong(blockStart)
        assertEquals(headerSize, footerSize)

        // Parse ID-value pair inside block
        var pos = blockStart + 8
        val pairLen = buf.getLong(pos)
        pos += 8
        val pairId = buf.getInt(pos)
        assertEquals(0x7109871a, pairId)
        val valueLen = (pairLen - 4).toInt()
        val signersSlice = ByteBuffer.wrap(apk, pos + 4, valueLen).order(ByteOrder.LITTLE_ENDIAN)

        fun slice(b: ByteBuffer): ByteBuffer {
            val len = b.int
            val sub = b.slice().order(ByteOrder.LITTLE_ENDIAN)
            sub.limit(len)
            b.position(b.position() + len)
            return sub
        }

        val signers = slice(signersSlice)
        val signer = slice(signers)
        val signedDataBuf = slice(signer)
        val signedDataBytes = ByteArray(signedDataBuf.remaining()).also {
            signedDataBuf.duplicate().get(it)
        }
        val signatures = slice(signer)
        val pubKeyBuf = slice(signer)
        val pubKeyBytes = ByteArray(pubKeyBuf.remaining()).also { pubKeyBuf.get(it) }

        val digests = slice(signedDataBuf)
        val certificates = slice(signedDataBuf)
        val additionalAttrs = slice(signedDataBuf)
        assertEquals(0, additionalAttrs.remaining())

        val digestPair = slice(digests)
        assertEquals(0x0103, digestPair.int)
        val storedDigest = ByteArray(digestPair.int).also { digestPair.get(it) }

        val certBytes = ByteArray(certificates.int).also { certificates.get(it) }
        val cert = java.security.cert.CertificateFactory.getInstance("X.509")
            .generateCertificate(certBytes.inputStream())
        assertArrayEquals(cert.publicKey.encoded, pubKeyBytes)

        val sigPair = slice(signatures)
        assertEquals(0x0103, sigPair.int)
        val sigBytes = ByteArray(sigPair.int).also { sigPair.get(it) }

        val rsaSig = java.security.Signature.getInstance("SHA256withRSA")
        rsaSig.initVerify(cert.publicKey)
        rsaSig.update(signedDataBytes)
        assertTrue("APK v2 RSA signature must verify", rsaSig.verify(sigBytes))

        // Verify chunked SHA-256 content digest across [zipContents, CD, patched EoCD]
        val patchedEocd = apk.copyOfRange(eocdOff, apk.size)
        ByteBuffer.wrap(patchedEocd).order(ByteOrder.LITTLE_ENDIAN).putInt(16, blockStart)
        val sections = listOf(
            apk.copyOfRange(0, blockStart),
            apk.copyOfRange(cdOffset, cdOffset + cdSize),
            patchedEocd
        )
        val chunkDigests = mutableListOf<ByteArray>()
        val chunkSize = 1024 * 1024
        for (sec in sections) {
            var off = 0
            while (off < sec.size) {
                val len = minOf(chunkSize, sec.size - off)
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xA5.toByte())
                md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(len).array())
                md.update(sec, off, len)
                chunkDigests.add(md.digest())
                off += len
            }
        }
        val topMd = MessageDigest.getInstance("SHA-256")
        topMd.update(0x5A.toByte())
        topMd.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(chunkDigests.size).array())
        chunkDigests.forEach { topMd.update(it) }
        assertArrayEquals("APK v2 content digest must match", storedDigest, topMd.digest())
    }
}
