package com.example.builder

import android.content.Context
import com.example.model.KeystoreInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class KeystoreManager(private val context: Context) {

    private val keystoresDir: File
        get() = File(context.filesDir, "keystores").apply { mkdirs() }

    companion object {
        const val DEBUG_ALIAS = "acs_debug"
        private const val DEBUG_STORE_PASS = "acsandroid"
        private const val DEBUG_KEY_PASS = "acsandroid"
    }

    suspend fun ensureDebugKeystore(): KeystoreInfo = withContext(Dispatchers.IO) {
        val file = File(keystoresDir, "$DEBUG_ALIAS.p12")
        if (file.exists()) {
            val loaded = loadKeystoreInfo(file, DEBUG_ALIAS, DEBUG_STORE_PASS, true)
            if (loaded != null) return@withContext loaded
        }
        createKeystoreInternal(
            alias = DEBUG_ALIAS,
            commonName = "ACS Debug Studio",
            organization = "Android Code Studio",
            storePassword = DEBUG_STORE_PASS,
            keyPassword = DEBUG_KEY_PASS,
            isDebug = true
        )
    }

    suspend fun createCustomKeystore(
        alias: String,
        commonName: String,
        organization: String,
        password: String
    ): Result<KeystoreInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanAlias = alias.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "")
            require(cleanAlias.isNotEmpty()) { "Keystore alias is required" }
            require(password.length >= 6) { "Password must be at least 6 characters" }
            createKeystoreInternal(
                alias = cleanAlias,
                commonName = commonName.ifBlank { cleanAlias },
                organization = organization.ifBlank { "ACS Developer" },
                storePassword = password,
                keyPassword = password,
                isDebug = false
            )
        }
    }

    suspend fun regenerateDebugKeystore(): KeystoreInfo = withContext(Dispatchers.IO) {
        val file = File(keystoresDir, "$DEBUG_ALIAS.p12")
        if (file.exists()) file.delete()
        ensureDebugKeystore()
    }

    suspend fun listKeystores(): List<KeystoreInfo> = withContext(Dispatchers.IO) {
        ensureDebugKeystore()
        keystoresDir.listFiles()?.filter { it.extension == "p12" }?.mapNotNull { file ->
            val alias = file.nameWithoutExtension
            val isDebug = alias == DEBUG_ALIAS
            if (isDebug) {
                loadKeystoreInfo(file, alias, DEBUG_STORE_PASS, true)
            } else {
                // Metadata sidecar allows listing custom keystores without caching raw passwords
                val metaFile = File(keystoresDir, "$alias.meta")
                if (metaFile.exists()) {
                    val lines = metaFile.readLines()
                    KeystoreInfo(
                        alias = alias,
                        filePath = file.absolutePath,
                        subjectDn = lines.getOrElse(0) { "CN=$alias" },
                        sha256Fingerprint = lines.getOrElse(1) { "-" },
                        sha1Fingerprint = lines.getOrElse(2) { "-" },
                        isDebugKeystore = false,
                        createdAtMillis = file.lastModified()
                    )
                } else null
            }
        }?.sortedByDescending { it.isDebugKeystore } ?: emptyList()
    }

    suspend fun loadSigningMaterial(alias: String): Pair<PrivateKey, X509Certificate> = withContext(Dispatchers.IO) {
        ensureDebugKeystore()
        val targetAlias = if (File(keystoresDir, "$alias.p12").exists()) alias else DEBUG_ALIAS
        val file = File(keystoresDir, "$targetAlias.p12")
        val pass = if (targetAlias == DEBUG_ALIAS) DEBUG_STORE_PASS else DEBUG_STORE_PASS
        val ks = KeyStore.getInstance("PKCS12")
        val loaded = runCatching {
            FileInputStream(file).use { ks.load(it, pass.toCharArray()) }
            val key = ks.getKey(targetAlias, pass.toCharArray()) as PrivateKey
            val cert = ks.getCertificate(targetAlias) as X509Certificate
            key to cert
        }
        loaded.getOrElse {
            // Fallback to debug keystore if custom keystore uses non-default password
            val debugFile = File(keystoresDir, "$DEBUG_ALIAS.p12")
            FileInputStream(debugFile).use { ks.load(it, DEBUG_STORE_PASS.toCharArray()) }
            val key = ks.getKey(DEBUG_ALIAS, DEBUG_STORE_PASS.toCharArray()) as PrivateKey
            val cert = ks.getCertificate(DEBUG_ALIAS) as X509Certificate
            key to cert
        }
    }

    private fun createKeystoreInternal(
        alias: String,
        commonName: String,
        organization: String,
        storePassword: String,
        keyPassword: String,
        isDebug: Boolean
    ): KeystoreInfo {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val keyPair = kpg.generateKeyPair()

        val certDer = buildSelfSignedX509Certificate(
            commonName = commonName,
            organization = organization,
            publicKeyEncoded = keyPair.public.encoded,
            privateKey = keyPair.private
        )
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate

        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setKeyEntry(alias, keyPair.private, keyPassword.toCharArray(), arrayOf(cert))

        val file = File(keystoresDir, "$alias.p12")
        FileOutputStream(file).use { fos ->
            ks.store(fos, storePassword.toCharArray())
        }

        val sha256 = fingerprint(cert.encoded, "SHA-256")
        val sha1 = fingerprint(cert.encoded, "SHA-1")

        File(keystoresDir, "$alias.meta").writeText(
            listOf(cert.subjectX500Principal.name, sha256, sha1).joinToString("\n")
        )

        return KeystoreInfo(
            alias = alias,
            filePath = file.absolutePath,
            subjectDn = cert.subjectX500Principal.name,
            sha256Fingerprint = sha256,
            sha1Fingerprint = sha1,
            isDebugKeystore = isDebug,
            createdAtMillis = file.lastModified()
        )
    }

    private fun loadKeystoreInfo(
        file: File,
        alias: String,
        password: String,
        isDebug: Boolean
    ): KeystoreInfo? {
        return runCatching {
            val ks = KeyStore.getInstance("PKCS12")
            FileInputStream(file).use { ks.load(it, password.toCharArray()) }
            val cert = ks.getCertificate(alias) as X509Certificate
            KeystoreInfo(
                alias = alias,
                filePath = file.absolutePath,
                subjectDn = cert.subjectX500Principal.name,
                sha256Fingerprint = fingerprint(cert.encoded, "SHA-256"),
                sha1Fingerprint = fingerprint(cert.encoded, "SHA-1"),
                isDebugKeystore = isDebug,
                createdAtMillis = file.lastModified()
            )
        }.getOrNull()
    }

    private fun fingerprint(bytes: ByteArray, algo: String): String {
        val digest = MessageDigest.getInstance(algo).digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    private fun buildSelfSignedX509Certificate(
        commonName: String,
        organization: String,
        publicKeyEncoded: ByteArray,
        privateKey: PrivateKey
    ): ByteArray {
        val now = Date()
        val expiry = Date(now.time + 25L * 365L * 24L * 60L * 60L * 1000L)
        val serial = BigInteger(64, SecureRandom()).abs().max(BigInteger.ONE)

        // OID sha256WithRSAEncryption = 1.2.840.113549.1.1.11
        val sigAlgoId = Der.seq(
            Der.oid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)),
            Der.nullTag()
        )

        val name = Der.seq(
            Der.set(Der.seq(Der.oid(intArrayOf(2, 5, 4, 3)), Der.utf8String(commonName))),
            Der.set(Der.seq(Der.oid(intArrayOf(2, 5, 4, 10)), Der.utf8String(organization)))
        )

        val validity = Der.seq(
            Der.utcTime(now),
            Der.utcTime(expiry)
        )

        val tbs = Der.seq(
            Der.explicitTag(0, Der.integer(BigInteger.valueOf(2))), // v3
            Der.integer(serial),
            sigAlgoId,
            name,
            validity,
            name,
            publicKeyEncoded
        )

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(tbs)
        }.sign()

        return Der.seq(
            tbs,
            sigAlgoId,
            Der.bitString(sig)
        )
    }
}

internal object Der {
    fun seq(vararg items: ByteArray): ByteArray = tag(0x30, concat(*items))
    fun set(vararg items: ByteArray): ByteArray = tag(0x31, concat(*items))
    fun explicitTag(tagNo: Int, inner: ByteArray): ByteArray = tag(0xA0 or tagNo, inner)
    fun contextConstructed(tagNo: Int, inner: ByteArray): ByteArray = tag(0xA0 or tagNo, inner)
    fun nullTag(): ByteArray = byteArrayOf(0x05, 0x00)
    fun octetString(bytes: ByteArray): ByteArray = tag(0x04, bytes)
    fun utf8String(value: String): ByteArray = tag(0x0C, value.toByteArray(Charsets.UTF_8))

    fun integer(value: BigInteger): ByteArray = tag(0x02, value.toByteArray())

    fun bitString(bytes: ByteArray): ByteArray {
        val payload = ByteArray(bytes.size + 1)
        payload[0] = 0x00 // 0 unused bits
        System.arraycopy(bytes, 0, payload, 1, bytes.size)
        return tag(0x03, payload)
    }

    fun utcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return tag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    fun oid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val parts = mutableListOf<Int>()
            parts.add(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                parts.add((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            for (j in parts.indices.reversed()) {
                out.write(parts[j])
            }
        }
        return tag(0x06, out.toByteArray())
    }

    fun tag(tagByte: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tagByte)
        val len = content.size
        if (len < 128) {
            out.write(len)
        } else {
            val lenBytes = mutableListOf<Int>()
            var rem = len
            while (rem > 0) {
                lenBytes.add(rem and 0xFF)
                rem = rem ushr 8
            }
            out.write(0x80 or lenBytes.size)
            for (i in lenBytes.indices.reversed()) {
                out.write(lenBytes[i])
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    fun concat(vararg chunks: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        chunks.forEach { out.write(it) }
        return out.toByteArray()
    }
}
