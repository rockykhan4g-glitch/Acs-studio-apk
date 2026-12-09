package com.example.builder

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ApkSigner {

    suspend fun signApk(
        unsignedApk: File,
        signedApk: File,
        privateKey: PrivateKey,
        certificate: X509Certificate
    ): File = withContext(Dispatchers.IO) {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(FileInputStream(unsignedApk)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && !entry.name.startsWith("META-INF/")) {
                    entries.add(entry.name to zis.readBytes())
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sha256 = MessageDigest.getInstance("SHA-256")
        val manifestBuf = StringBuilder().apply {
            append("Manifest-Version: 1.0\r\n")
            append("Created-By: ACS Android Code Studio\r\n\r\n")
        }

        val sfEntriesBuf = StringBuilder()
        for ((name, bytes) in entries) {
            val digestB64 = Base64.encodeToString(sha256.digest(bytes), Base64.NO_WRAP)
            val section = "Name: $name\r\nSHA-256-Digest: $digestB64\r\n\r\n"
            manifestBuf.append(section)

            val sectionDigestB64 = Base64.encodeToString(
                sha256.digest(section.toByteArray(Charsets.UTF_8)),
                Base64.NO_WRAP
            )
            sfEntriesBuf.append("Name: $name\r\nSHA-256-Digest: $sectionDigestB64\r\n\r\n")
        }

        val manifestBytes = manifestBuf.toString().toByteArray(Charsets.UTF_8)
        val manifestDigestB64 = Base64.encodeToString(sha256.digest(manifestBytes), Base64.NO_WRAP)

        val sfHeader = StringBuilder().apply {
            append("Signature-Version: 1.0\r\n")
            append("Created-By: ACS Android Code Studio\r\n")
            append("SHA-256-Digest-Manifest: $manifestDigestB64\r\n\r\n")
            append(sfEntriesBuf)
        }
        val sfBytes = sfHeader.toString().toByteArray(Charsets.UTF_8)
        val certRsaBytes = buildPkcs7SignedData(sfBytes, privateKey, certificate)

        signedApk.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(signedApk)).use { zos ->
            for ((name, bytes) in entries) {
                writeZipEntry(zos, name, bytes, uncompressed = name == "resources.arsc")
            }
            writeZipEntry(zos, "META-INF/MANIFEST.MF", manifestBytes, uncompressed = false)
            writeZipEntry(zos, "META-INF/CERT.SF", sfBytes, uncompressed = false)
            writeZipEntry(zos, "META-INF/CERT.RSA", certRsaBytes, uncompressed = false)
        }
        signedApk
    }

    private fun writeZipEntry(
        zos: ZipOutputStream,
        name: String,
        data: ByteArray,
        uncompressed: Boolean
    ) {
        val entry = ZipEntry(name)
        if (uncompressed) {
            entry.method = ZipEntry.STORED
            entry.size = data.size.toLong()
            entry.compressedSize = data.size.toLong()
            val crc = CRC32().apply { update(data) }
            entry.crc = crc.value
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun buildPkcs7SignedData(
        contentToSign: ByteArray,
        privateKey: PrivateKey,
        cert: X509Certificate
    ): ByteArray {
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(contentToSign)
        }.sign()

        val sha256Oid = Der.seq(Der.oid(intArrayOf(2, 16, 840, 1, 101, 3, 4, 2, 1)), Der.nullTag())
        val rsaEncryptionOid = Der.seq(Der.oid(intArrayOf(1, 2, 840, 113549, 1, 1, 1)), Der.nullTag())
        val dataOid = Der.oid(intArrayOf(1, 2, 840, 113549, 1, 7, 1))
        val signedDataOid = Der.oid(intArrayOf(1, 2, 840, 113549, 1, 7, 2))

        val issuerAndSerial = Der.seq(
            cert.issuerX500Principal.encoded,
            Der.integer(cert.serialNumber)
        )

        val signerInfo = Der.seq(
            Der.integer(java.math.BigInteger.ONE), // version 1
            issuerAndSerial,
            sha256Oid,
            rsaEncryptionOid,
            Der.octetString(signature)
        )

        val signedData = Der.seq(
            Der.integer(java.math.BigInteger.ONE), // version 1
            Der.set(sha256Oid),
            Der.seq(dataOid), // detached signature contentInfo
            Der.contextConstructed(0, cert.encoded),
            Der.set(signerInfo)
        )

        return Der.seq(
            signedDataOid,
            Der.explicitTag(0, signedData)
        )
    }
}
