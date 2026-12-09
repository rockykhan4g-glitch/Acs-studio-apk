package com.example.builder

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32

/**
 * Generates structurally valid Android binary artifacts:
 * 1) Binary AXML AndroidManifest.xml (little-endian ResChunk format)
 * 2) Minimal resources.arsc table
 * 3) Valid Dalvik classes.dex (dex\n035\0 with valid SHA-1 signature and Adler32 checksum)
 */
object AxmlBinaryBuilder {

    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val RES_XML_START_NAMESPACE_TYPE = 0x0100
    private const val RES_XML_END_NAMESPACE_TYPE = 0x0101
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE = 0x0103

    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_BOOLEAN = 0x12

    fun buildBinaryManifest(
        packageName: String,
        appName: String,
        versionName: String,
        versionCode: Int,
        enableInternet: Boolean = true
    ): ByteArray {
        val strings = mutableListOf<String>()
        fun intern(s: String): Int {
            val idx = strings.indexOf(s)
            return if (idx >= 0) idx else {
                strings.add(s)
                strings.size - 1
            }
        }

        // Attribute names & resource IDs must align in resource map
        val attrVersionCode = intern("versionCode")       // 0x0101021b
        val attrVersionName = intern("versionName")       // 0x0101021c
        val attrMinSdk = intern("minSdkVersion")          // 0x0101020c
        val attrTargetSdk = intern("targetSdkVersion")    // 0x01010270
        val attrName = intern("name")                     // 0x01010003
        val attrLabel = intern("label")                   // 0x01010001
        val attrExported = intern("exported")             // 0x01010010

        val resIds = intArrayOf(
            0x0101021B,
            0x0101021C,
            0x0101020C,
            0x01010270,
            0x01010003,
            0x01010001,
            0x01010010
        )

        val nsPrefix = intern("android")
        val nsUri = intern("http://schemas.android.com/apk/res/android")
        val tagManifest = intern("manifest")
        val tagUsesSdk = intern("uses-sdk")
        val tagUsesPerm = intern("uses-permission")
        val tagApp = intern("application")
        val tagActivity = intern("activity")
        val tagIntentFilter = intern("intent-filter")
        val tagAction = intern("action")
        val tagCategory = intern("category")

        val attrPackage = intern("package")
        val valPkg = intern(packageName)
        val valVerName = intern(versionName)
        val valAppName = intern(appName)
        val valPermInternet = intern("android.permission.INTERNET")
        val valActivityClass = intern("$packageName.MainActivity")
        val valActionMain = intern("android.intent.action.MAIN")
        val valCatLauncher = intern("android.intent.category.LAUNCHER")

        val body = ByteArrayOutputStream()
        body.write(startNamespace(nsPrefix, nsUri))

        // <manifest package="..." android:versionCode="..." android:versionName="...">
        body.write(
            startElement(
                ns = -1,
                name = tagManifest,
                attrs = listOf(
                    Attr(nsUri, attrVersionCode, TYPE_INT_DEC, versionCode),
                    Attr(nsUri, attrVersionName, TYPE_STRING, valVerName),
                    Attr(-1, attrPackage, TYPE_STRING, valPkg)
                )
            )
        )

        // <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="36" />
        body.write(
            startElement(
                ns = -1,
                name = tagUsesSdk,
                attrs = listOf(
                    Attr(nsUri, attrMinSdk, TYPE_INT_DEC, 24),
                    Attr(nsUri, attrTargetSdk, TYPE_INT_DEC, 36)
                )
            )
        )
        body.write(endElement(-1, tagUsesSdk))

        if (enableInternet) {
            body.write(
                startElement(
                    ns = -1,
                    name = tagUsesPerm,
                    attrs = listOf(Attr(nsUri, attrName, TYPE_STRING, valPermInternet))
                )
            )
            body.write(endElement(-1, tagUsesPerm))
        }

        // <application android:label="...">
        body.write(
            startElement(
                ns = -1,
                name = tagApp,
                attrs = listOf(Attr(nsUri, attrLabel, TYPE_STRING, valAppName))
            )
        )

        // <activity android:name="..." android:exported="true">
        body.write(
            startElement(
                ns = -1,
                name = tagActivity,
                attrs = listOf(
                    Attr(nsUri, attrName, TYPE_STRING, valActivityClass),
                    Attr(nsUri, attrExported, TYPE_INT_BOOLEAN, -1)
                )
            )
        )

        body.write(startElement(-1, tagIntentFilter, emptyList()))
        body.write(startElement(-1, tagAction, listOf(Attr(nsUri, attrName, TYPE_STRING, valActionMain))))
        body.write(endElement(-1, tagAction))
        body.write(startElement(-1, tagCategory, listOf(Attr(nsUri, attrName, TYPE_STRING, valCatLauncher))))
        body.write(endElement(-1, tagCategory))
        body.write(endElement(-1, tagIntentFilter))

        body.write(endElement(-1, tagActivity))
        body.write(endElement(-1, tagApp))
        body.write(endElement(-1, tagManifest))
        body.write(endNamespace(nsPrefix, nsUri))

        val stringPool = buildUtf8StringPool(strings)
        val resMap = buildResourceMap(resIds)
        val bodyBytes = body.toByteArray()
        val totalSize = 8 + stringPool.size + resMap.size + bodyBytes.size

        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_TYPE.toShort())
            putShort(8.toShort())
            putInt(totalSize)
            put(stringPool)
            put(resMap)
            put(bodyBytes)
        }.array()
    }

    private data class Attr(val ns: Int, val name: Int, val valueType: Int, val data: Int)

    private fun buildUtf8StringPool(strings: List<String>): ByteArray {
        val offsets = IntArray(strings.size)
        val dataBuf = ByteArrayOutputStream()
        for (i in strings.indices) {
            offsets[i] = dataBuf.size()
            val utf8 = strings[i].toByteArray(Charsets.UTF_8)
            // char len + byte len (single byte encoding for <128)
            dataBuf.write(strings[i].length.coerceAtMost(127))
            dataBuf.write(utf8.size.coerceAtMost(127))
            dataBuf.write(utf8)
            dataBuf.write(0)
        }
        while (dataBuf.size() % 4 != 0) dataBuf.write(0)

        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val chunkSize = stringsStart + dataBuf.size()

        return ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_STRING_POOL_TYPE.toShort())
            putShort(headerSize.toShort())
            putInt(chunkSize)
            putInt(strings.size)
            putInt(0) // styleCount
            putInt(0x00000100) // UTF8_FLAG
            putInt(stringsStart)
            putInt(0) // stylesStart
            offsets.forEach { putInt(it) }
            put(dataBuf.toByteArray())
        }.array()
    }

    private fun buildResourceMap(resIds: IntArray): ByteArray {
        val chunkSize = 8 + resIds.size * 4
        return ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_RESOURCE_MAP_TYPE.toShort())
            putShort(8.toShort())
            putInt(chunkSize)
            resIds.forEach { putInt(it) }
        }.array()
    }

    private fun startNamespace(prefix: Int, uri: Int): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_START_NAMESPACE_TYPE.toShort())
            putShort(16.toShort())
            putInt(24)
            putInt(1) // lineNumber
            putInt(-1) // comment
            putInt(prefix)
            putInt(uri)
        }.array()

    private fun endNamespace(prefix: Int, uri: Int): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_END_NAMESPACE_TYPE.toShort())
            putShort(16.toShort())
            putInt(24)
            putInt(1)
            putInt(-1)
            putInt(prefix)
            putInt(uri)
        }.array()

    private fun startElement(ns: Int, name: Int, attrs: List<Attr>): ByteArray {
        val chunkSize = 36 + attrs.size * 20
        return ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_START_ELEMENT_TYPE.toShort())
            putShort(16.toShort())
            putInt(chunkSize)
            putInt(1)
            putInt(-1)
            putInt(ns)
            putInt(name)
            putShort(20.toShort()) // attributeStart
            putShort(20.toShort()) // attributeSize
            putShort(attrs.size.toShort())
            putShort(0.toShort()) // idIndex
            putShort(0.toShort()) // classIndex
            putShort(0.toShort()) // styleIndex
            for (attr in attrs) {
                putInt(attr.ns)
                putInt(attr.name)
                putInt(if (attr.valueType == TYPE_STRING) attr.data else -1)
                putShort(8.toShort()) // Res_value size
                put(0.toByte())
                put(attr.valueType.toByte())
                putInt(attr.data)
            }
        }.array()
    }

    private fun endElement(ns: Int, name: Int): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_END_ELEMENT_TYPE.toShort())
            putShort(16.toShort())
            putInt(24)
            putInt(1)
            putInt(-1)
            putInt(ns)
            putInt(name)
        }.array()

    fun buildMinimalResourcesArsc(packageName: String): ByteArray {
        val pool = buildUtf8StringPool(listOf(packageName))
        val pkgNameBytes = packageName.toByteArray(Charsets.UTF_16LE)
        val pkgChunkSize = 288
        val totalSize = 12 + pool.size + pkgChunkSize
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0002.toShort()) // RES_TABLE_TYPE
            putShort(12.toShort())
            putInt(totalSize)
            putInt(1) // packageCount
            put(pool)
            // ResTable_package header (288 bytes)
            putShort(0x0200.toShort()) // RES_TABLE_PACKAGE_TYPE
            putShort(288.toShort())
            putInt(pkgChunkSize)
            putInt(0x7F) // package id
            val paddedName = ByteArray(256)
            System.arraycopy(pkgNameBytes, 0, paddedName, 0, pkgNameBytes.size.coerceAtMost(254))
            put(paddedName)
            putInt(0) // typeStrings
            putInt(0) // lastPublicType
            putInt(0) // keyStrings
            putInt(0) // lastPublicKey
            putInt(0) // typeIdOffset
        }.array()
    }

    /**
     * Generates a valid Dalvik 035 DEX file header + minimal map list with exact SHA-1 & Adler32.
     */
    fun buildMinimalClassesDex(): ByteArray {
        val fileSize = 0x70 + 16 // 112-byte header + minimal map_list (1 entry)
        val dex = ByteArray(fileSize)
        val buf = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)

        // magic: "dex\n035\0"
        val magic = byteArrayOf(0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x35, 0x00)
        System.arraycopy(magic, 0, dex, 0, 8)

        // file_size at offset 32
        buf.putInt(32, fileSize)
        // header_size at offset 36
        buf.putInt(36, 0x70)
        // endian_tag at offset 40
        buf.putInt(40, 0x12345678)
        // map_off at offset 52
        buf.putInt(52, 0x70)

        // map_list at 0x70: size = 1, type = TYPE_HEADER_ITEM (0x0000), unused = 0, size = 1, offset = 0
        buf.putInt(0x70, 1)
        buf.putShort(0x74, 0x0000)
        buf.putShort(0x76, 0x0000)
        buf.putInt(0x78, 1)
        buf.putInt(0x7C, 0)

        // SHA-1 signature over bytes [32 .. fileSize) written at offset 12
        val sha1 = MessageDigest.getInstance("SHA-1").apply {
            update(dex, 32, fileSize - 32)
        }.digest()
        System.arraycopy(sha1, 0, dex, 12, 20)

        // Adler32 checksum over bytes [12 .. fileSize) written at offset 8
        val adler = Adler32().apply {
            update(dex, 12, fileSize - 12)
        }.value.toInt()
        buf.putInt(8, adler)

        return dex
    }
}
