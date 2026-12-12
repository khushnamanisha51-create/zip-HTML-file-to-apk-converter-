package com.example.apkbuilder

import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Packages APK entries with 4-byte aligned STORED resources.arsc,
 * signs with JAR v1 (MANIFEST.MF, CERT.SF, CERT.RSA) AND APK Signature Scheme v2.
 */
object ApkSigner {

    data class SigningMaterial(
        val keyPair: KeyPair,
        val certDer: ByteArray,
        val sha256Fingerprint: String
    )

    private data class ZipEntryInput(
        val name: String,
        val data: ByteArray,
        val storeUncompressed: Boolean
    )

    private data class WrittenRecord(
        val name: String,
        val method: Int,
        val crc: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
        val compressedBytes: ByteArray,
        val extra: ByteArray
    )

    fun loadOrCreateSigningKey(keyDir: File): SigningMaterial {
        keyDir.mkdirs()
        val privFile = File(keyDir, "web2apk_rsa_priv.der")
        val pubFile = File(keyDir, "web2apk_rsa_pub.der")
        val certFile = File(keyDir, "web2apk_cert.der")

        val keyPair: KeyPair
        val certDer: ByteArray

        if (privFile.exists() && pubFile.exists() && certFile.exists()) {
            val kf = KeyFactory.getInstance("RSA")
            val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
            val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
            keyPair = KeyPair(pub, priv)
            certDer = certFile.readBytes()
        } else {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            keyPair = kpg.generateKeyPair()
            certDer = generateSelfSignedX509Der(keyPair)
            privFile.writeBytes(keyPair.private.encoded)
            pubFile.writeBytes(keyPair.public.encoded)
            certFile.writeBytes(certDer)
        }

        // Verify cert parses cleanly via standard X.509 CertificateFactory
        CertificateFactory.getInstance("X.509").generateCertificate(certDer.inputStream()) as X509Certificate

        val digest = MessageDigest.getInstance("SHA-256").digest(certDer)
        val fingerprint = digest.joinToString(":") { "%02X".format(it) }
        return SigningMaterial(keyPair, certDer, fingerprint)
    }

    fun buildAndSignApk(
        entries: Map<String, ByteArray>,
        outputFile: File,
        signing: SigningMaterial
    ) {
        val sortedNames = entries.keys.sorted()

        // 1. Prepare JAR v1 signature files
        val manifestBytes = buildManifestMf(sortedNames, entries)
        val certSfBytes = buildCertSf(manifestBytes, sortedNames, entries)
        val certRsaBytes = buildPkcs7SignedData(certSfBytes, signing.certDer, signing.keyPair.private)

        val allEntries = mutableListOf<ZipEntryInput>()
        allEntries.add(ZipEntryInput("META-INF/MANIFEST.MF", manifestBytes, false))
        allEntries.add(ZipEntryInput("META-INF/CERT.SF", certSfBytes, false))
        allEntries.add(ZipEntryInput("META-INF/CERT.RSA", certRsaBytes, false))
        for (name in sortedNames) {
            allEntries.add(
                ZipEntryInput(
                    name = name,
                    data = entries.getValue(name),
                    storeUncompressed = (name == "resources.arsc")
                )
            )
        }

        // 2. Write ZIP contents with 4-byte ZipAlign for STORED entries (resources.arsc)
        val contentBuffer = ByteArrayOutputStream()
        val records = mutableListOf<WrittenRecord>()

        for (item in allEntries) {
            val nameBytes = item.name.toByteArray(StandardCharsets.UTF_8)
            val crc32 = CRC32().apply { update(item.data) }.value
            val localOffset = contentBuffer.size().toLong()

            val method: Int
            val payload: ByteArray
            if (item.storeUncompressed) {
                method = 0 // STORED
                payload = item.data
            } else {
                method = 8 // DEFLATED
                payload = deflateRaw(item.data)
            }

            // Align STORED payload to 4-byte boundary via extra field
            val extra = if (item.storeUncompressed) {
                val dataStart = localOffset + 30 + nameBytes.size
                val pad = ((4 - (dataStart % 4)) % 4).toInt()
                ByteArray(pad)
            } else {
                ByteArray(0)
            }

            val lfh = ByteBuffer.allocate(30 + nameBytes.size + extra.size).order(ByteOrder.LITTLE_ENDIAN)
            lfh.putInt(0x04034b50) // Local file header signature
            lfh.putShort(20) // version needed
            lfh.putShort(0x0800.toShort()) // UTF-8 flag
            lfh.putShort(method.toShort())
            lfh.putShort(0) // mod time
            lfh.putShort(0x5421.toShort()) // mod date
            lfh.putInt(crc32.toInt())
            lfh.putInt(payload.size)
            lfh.putInt(item.data.size)
            lfh.putShort(nameBytes.size.toShort())
            lfh.putShort(extra.size.toShort())
            lfh.put(nameBytes)
            lfh.put(extra)

            contentBuffer.write(lfh.array())
            contentBuffer.write(payload)

            records.add(
                WrittenRecord(
                    name = item.name,
                    method = method,
                    crc = crc32,
                    compressedSize = payload.size.toLong(),
                    uncompressedSize = item.data.size.toLong(),
                    localHeaderOffset = localOffset,
                    compressedBytes = payload,
                    extra = extra
                )
            )
        }

        val zipContentsBytes = contentBuffer.toByteArray()
        val cdBytes = buildCentralDirectory(records)
        val cdOffsetBeforeSigningBlock = zipContentsBytes.size.toLong()
        val eocdForDigest = buildEocd(records.size, cdBytes.size, cdOffsetBeforeSigningBlock)

        // 3. Build APK Signature Scheme v2 Block
        val apkSigBlock = buildApkSigningBlockV2(
            zipContentsBytes,
            cdBytes,
            eocdForDigest,
            signing
        )

        val finalCdOffset = zipContentsBytes.size.toLong() + apkSigBlock.size.toLong()
        val finalEocd = buildEocd(records.size, cdBytes.size, finalCdOffset)

        outputFile.parentFile?.mkdirs()
        outputFile.outputStream().buffered().use { out ->
            out.write(zipContentsBytes)
            out.write(apkSigBlock)
            out.write(cdBytes)
            out.write(finalEocd)
        }
    }

    private fun buildCentralDirectory(records: List<WrittenRecord>): ByteArray {
        val out = ByteArrayOutputStream()
        for (rec in records) {
            val nameBytes = rec.name.toByteArray(StandardCharsets.UTF_8)
            val cdh = ByteBuffer.allocate(46 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            cdh.putInt(0x02014b50) // Central dir signature
            cdh.putShort(20) // version made by
            cdh.putShort(20) // version needed
            cdh.putShort(0x0800.toShort()) // UTF-8
            cdh.putShort(rec.method.toShort())
            cdh.putShort(0) // mod time
            cdh.putShort(0x5421.toShort()) // mod date
            cdh.putInt(rec.crc.toInt())
            cdh.putInt(rec.compressedSize.toInt())
            cdh.putInt(rec.uncompressedSize.toInt())
            cdh.putShort(nameBytes.size.toShort())
            cdh.putShort(0) // extra len
            cdh.putShort(0) // comment len
            cdh.putShort(0) // disk number
            cdh.putShort(0) // internal attrs
            cdh.putInt(0) // external attrs
            cdh.putInt(rec.localHeaderOffset.toInt())
            cdh.put(nameBytes)
            out.write(cdh.array())
        }
        return out.toByteArray()
    }

    private fun buildEocd(entryCount: Int, cdSize: Int, cdOffset: Long): ByteArray {
        val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        eocd.putInt(0x06054b50)
        eocd.putShort(0)
        eocd.putShort(0)
        eocd.putShort(entryCount.toShort())
        eocd.putShort(entryCount.toShort())
        eocd.putInt(cdSize)
        eocd.putInt(cdOffset.toInt())
        eocd.putShort(0)
        return eocd.array()
    }

    private fun buildApkSigningBlockV2(
        zipContents: ByteArray,
        cdBytes: ByteArray,
        eocdBytes: ByteArray,
        signing: SigningMaterial
    ): ByteArray {
        val contentDigest = computeApkV2Sha256Digest(zipContents, cdBytes, eocdBytes)
        val algoId = 0x0103 // RSA_PKCS1_V1_5_WITH_SHA256

        // signedData: digests(seq), certificates(seq), additionalAttributes(seq)
        val digestEntry = lengthPrefixedBytes(
            ByteBuffer.allocate(8 + contentDigest.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(algoId)
                putInt(contentDigest.size)
                put(contentDigest)
            }.array()
        )
        val digestsSeq = lengthPrefixedBytes(digestEntry)
        val certsSeq = lengthPrefixedBytes(lengthPrefixedBytes(signing.certDer))
        val attrsSeq = ByteArray(4) // 4-byte uint32(0) length for empty additionalAttributes

        val signedData = ByteArrayOutputStream().apply {
            write(digestsSeq)
            write(certsSeq)
            write(attrsSeq)
        }.toByteArray()

        val sigBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(signing.keyPair.private)
            update(signedData)
            sign()
        }

        val signatureEntry = lengthPrefixedBytes(
            ByteBuffer.allocate(8 + sigBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(algoId)
                putInt(sigBytes.size)
                put(sigBytes)
            }.array()
        )
        val signaturesSeq = lengthPrefixedBytes(signatureEntry)
        val pubKeyEncoded = signing.keyPair.public.encoded

        val signerBytes = ByteArrayOutputStream().apply {
            write(lengthPrefixedBytes(signedData))
            write(signaturesSeq)
            write(lengthPrefixedBytes(pubKeyEncoded))
        }.toByteArray()

        // Pair value for 0x7109871a is length-prefixed sequence of length-prefixed signers
        val v2BlockValue = lengthPrefixedBytes(lengthPrefixedBytes(signerBytes))

        // ID-value pair: uint64 pairSize, uint32 id(0x7109871a), value
        val pairLen = 4L + v2BlockValue.size.toLong()
        val pairTotal = 8 + 4 + v2BlockValue.size
        // APK Signing Block has size-of-block header/footer + "APK Sig Block 42"
        val sizeOfBlockExcludingFirstUint64 = pairTotal.toLong() + 8L + 16L
        val totalBlockSize = 8 + sizeOfBlockExcludingFirstUint64.toInt()

        val block = ByteBuffer.allocate(totalBlockSize).order(ByteOrder.LITTLE_ENDIAN)
        block.putLong(sizeOfBlockExcludingFirstUint64)
        block.putLong(pairLen)
        block.putInt(0x7109871a) // APK Signature Scheme v2 Block ID
        block.put(v2BlockValue)
        block.putLong(sizeOfBlockExcludingFirstUint64)
        block.put("APK Sig Block 42".toByteArray(StandardCharsets.US_ASCII))
        return block.array()
    }

    private fun computeApkV2Sha256Digest(
        section1: ByteArray,
        section2: ByteArray,
        section3: ByteArray
    ): ByteArray {
        val chunkDigests = mutableListOf<ByteArray>()
        val chunkSize = 1024 * 1024 // 1 MB chunks
        for (section in listOf(section1, section2, section3)) {
            var offset = 0
            if (section.isEmpty()) {
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xA5.toByte())
                md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(0).array())
                chunkDigests.add(md.digest())
                continue
            }
            while (offset < section.size) {
                val len = minOf(chunkSize, section.size - offset)
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xA5.toByte())
                md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(len).array())
                md.update(section, offset, len)
                chunkDigests.add(md.digest())
                offset += len
            }
        }
        val topMd = MessageDigest.getInstance("SHA-256")
        topMd.update(0x5A.toByte())
        topMd.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(chunkDigests.size).array())
        for (d in chunkDigests) {
            topMd.update(d)
        }
        return topMd.digest()
    }

    private fun lengthPrefixedBytes(data: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(4 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(data.size)
        buf.put(data)
        return buf.array()
    }

    private fun deflateRaw(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            out.write(buf, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun buildManifestMf(names: List<String>, entries: Map<String, ByteArray>): ByteArray {
        val encoder = Base64.getEncoder()
        val sb = StringBuilder()
        sb.append("Manifest-Version: 1.0\r\n")
        sb.append("Created-By: Web2APK Studio\r\n\r\n")
        for (name in names) {
            val hash = MessageDigest.getInstance("SHA-256").digest(entries.getValue(name))
            sb.append("Name: ").append(name).append("\r\n")
            sb.append("SHA-256-Digest: ").append(encoder.encodeToString(hash)).append("\r\n\r\n")
        }
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun buildCertSf(
        manifestBytes: ByteArray,
        names: List<String>,
        entries: Map<String, ByteArray>
    ): ByteArray {
        val encoder = Base64.getEncoder()
        val manifestDigest = MessageDigest.getInstance("SHA-256").digest(manifestBytes)
        val sb = StringBuilder()
        sb.append("Signature-Version: 1.0\r\n")
        sb.append("Created-By: Web2APK Studio\r\n")
        sb.append("SHA-256-Digest-Manifest: ").append(encoder.encodeToString(manifestDigest)).append("\r\n\r\n")
        for (name in names) {
            val hash = MessageDigest.getInstance("SHA-256").digest(entries.getValue(name))
            val section = "Name: $name\r\nSHA-256-Digest: ${encoder.encodeToString(hash)}\r\n\r\n"
            val sectionDigest = MessageDigest.getInstance("SHA-256").digest(section.toByteArray(StandardCharsets.UTF_8))
            sb.append("Name: ").append(name).append("\r\n")
            sb.append("SHA-256-Digest: ").append(encoder.encodeToString(sectionDigest)).append("\r\n\r\n")
        }
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    /**
     * Generates a self-signed X.509 v3 DER certificate in pure ASN.1 DER.
     */
    private fun generateSelfSignedX509Der(keyPair: KeyPair): ByteArray {
        val serial = derInteger(BigInteger.valueOf(System.currentTimeMillis() and 0x7FFFFFFFL))
        // SHA256withRSA OID: 1.2.840.113549.1.1.11 + NULL
        val sigAlgId = derSequence(derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)), derNull())

        val rdn = derSet(
            derSequence(
                derOid(intArrayOf(2, 5, 4, 3)), // CN
                derUtf8String("Web2APK Studio")
            )
        )
        val name = derSequence(rdn)

        val now = System.currentTimeMillis()
        val notBefore = formatUtcTime(Date(now - 86_400_000L))
        val notAfter = formatUtcTime(Date(now + 25L * 365L * 86_400_000L))
        val validity = derSequence(notBefore, notAfter)

        val spki = keyPair.public.encoded // already X.509 SubjectPublicKeyInfo DER

        val tbsCert = derSequence(
            derContextExplicit(0, derInteger(BigInteger.valueOf(2))), // v3
            serial,
            sigAlgId,
            name, // issuer
            validity,
            name, // subject
            spki
        )

        val sigBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(keyPair.private)
            update(tbsCert)
            sign()
        }

        return derSequence(tbsCert, sigAlgId, derBitString(sigBytes))
    }

    /**
     * Builds a valid DER-encoded PKCS#7 ContentInfo wrapping SignedData for META-INF/CERT.RSA.
     */
    private fun buildPkcs7SignedData(
        sfBytes: ByteArray,
        certDer: ByteArray,
        privateKey: PrivateKey
    ): ByteArray {
        val sha256AlgId = derSequence(derOid(intArrayOf(2, 16, 840, 1, 101, 3, 4, 2, 1)), derNull())
        val rsaEncAlgId = derSequence(derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 1)), derNull())

        val certObj = CertificateFactory.getInstance("X.509")
            .generateCertificate(certDer.inputStream()) as X509Certificate

        val issuerAndSerial = derSequence(
            certObj.issuerX500Principal.encoded,
            derInteger(certObj.serialNumber)
        )

        val signatureBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(privateKey)
            update(sfBytes)
            sign()
        }

        val signerInfo = derSequence(
            derInteger(BigInteger.ONE), // version
            issuerAndSerial,
            sha256AlgId,
            rsaEncAlgId,
            derOctetString(signatureBytes)
        )

        val contentInfoData = derSequence(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 7, 1)) // data OID (detached)
        )

        val signedData = derSequence(
            derInteger(BigInteger.ONE), // version
            derSet(sha256AlgId), // digestAlgorithms
            contentInfoData,
            derContextExplicit(0, certDer), // certificates [0] IMPLICIT/SET wrapper
            derSet(signerInfo)
        )

        return derSequence(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 7, 2)), // signedData OID
            derContextExplicit(0, signedData)
        )
    }

    // --- Minimal ASN.1 DER Helpers ---

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val lenBytes = encodeDerLength(content.size)
        return ByteArray(1 + lenBytes.size + content.size).apply {
            this[0] = tag.toByte()
            System.arraycopy(lenBytes, 0, this, 1, lenBytes.size)
            System.arraycopy(content, 0, this, 1 + lenBytes.size, content.size)
        }
    }

    private fun encodeDerLength(len: Int): ByteArray {
        if (len < 0x80) return byteArrayOf(len.toByte())
        val bytes = mutableListOf<Byte>()
        var v = len
        while (v > 0) {
            bytes.add(0, (v and 0xFF).toByte())
            v = v ushr 8
        }
        return byteArrayOf((0x80 or bytes.size).toByte()) + bytes.toByteArray()
    }

    private fun derSequence(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derTag(0x30, out.toByteArray())
    }

    private fun derSet(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derTag(0x31, out.toByteArray())
    }

    private fun derContextExplicit(tagNum: Int, content: ByteArray): ByteArray =
        derTag(0xA0 or tagNum, content)

    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

    private fun derInteger(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())

    private fun derOctetString(bytes: ByteArray): ByteArray = derTag(0x04, bytes)

    private fun derBitString(bytes: ByteArray): ByteArray = derTag(0x03, byteArrayOf(0x00) + bytes)

    private fun derUtf8String(text: String): ByteArray =
        derTag(0x0C, text.toByteArray(StandardCharsets.UTF_8))

    private fun derOid(nodes: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(nodes[0] * 40 + nodes[1])
        for (i in 2 until nodes.size) {
            var v = nodes[i]
            val stack = mutableListOf<Int>()
            stack.add(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                stack.add(0x80 or (v and 0x7F))
                v = v ushr 7
            }
            stack.reversed().forEach { out.write(it) }
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun formatUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTag(0x17, fmt.format(date).toByteArray(StandardCharsets.US_ASCII))
    }
}
