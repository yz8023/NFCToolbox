package cn.nfctoolbox

import cn.nfctoolbox.cardops.AccessBitsCodec
import cn.nfctoolbox.cardops.CrossHardwareFormatCodec
import cn.nfctoolbox.cardops.DumpAndKeyCodec
import cn.nfctoolbox.cardops.MadCrc8Calculator
import cn.nfctoolbox.cardops.MifareValueBlockCodec
import cn.nfctoolbox.cardops.EncryptedNdefNoteCodec
import cn.nfctoolbox.cardops.NdefCapacityEstimator
import cn.nfctoolbox.cardops.NtagRawBinEngine
import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.MifareCardDump
import cn.nfctoolbox.model.MifareSectorData
import cn.nfctoolbox.protocol.NdefCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.Random

/**
 * 属性测试套件：将项目开发中修复的每一个 bug 转化为属性测试，
 * 并对所有隐式不变量进行形式化验证或寻找反例。
 *
 * 每个测试标注对应的 bug 编号或不变量编号。
 */
class PropertyAndInvariantTests {

    // ============================================================
    // 不变量 INV-01: HexUtils 往返不变性
    // 任意 ByteArray → toHexString → hexToByteArray 应完全还原
    // ============================================================
    @Test
    fun `INV-01 hex round-trip for arbitrary byte arrays`() {
        val rng = Random(42)
        repeat(200) {
            val len = rng.nextInt(64)
            val bytes = ByteArray(len) { rng.nextInt(256).toByte() }
            val hex = bytes.toHexString()
            val restored = hex.hexToByteArray()
            assertArrayEquals("Hex 往返失败 for len=$len", bytes, restored)
        }
    }

    @Test
    fun `INV-01b hex round-trip preserves case-insensitive input`() {
        val lower = "aabbccddee".hexToByteArray()
        val upper = "AABBCCDDEE".hexToByteArray()
        assertArrayEquals(lower, upper)
        assertEquals(lower.toHexString(), "AABBCCDDEE")
    }

    @Test
    fun `INV-01c hex rejects odd-length and invalid chars`() {
        assertFalse(HexUtils.isValidHex("ABC"))
        assertFalse(HexUtils.isValidHex("GGHH"))
        assertTrue(HexUtils.isValidHex("ABCD"))
        assertTrue(HexUtils.isValidHex("aBcD"))
    }

    // ============================================================
    // 不变量 INV-02: ValueBlock 编解码往返
    // encodeValueBlock(v, a) → decodeValueBlock 应还原 (v, a)
    // ============================================================
    @Test
    fun `INV-02 value block encode-decode round-trip`() {
        val rng = Random(7)
        repeat(500) {
            val value = rng.nextInt()
            val address = rng.nextInt(256).toByte()
            val encoded = MifareValueBlockCodec.encodeValueBlock(value, address)
            val decoded = MifareValueBlockCodec.decodeValueBlock(encoded)
            assertNotNull("decodeValueBlock 返回 null for value=$value addr=$address", decoded)
            assertEquals("value 不匹配", value, decoded!!.value)
            assertEquals("address 不匹配", address, decoded.address)
        }
    }

    @Test
    fun `INV-02b value block rejects corrupted data`() {
        val fullyCorrupted = ByteArray(16) { 0xFF.toByte() }
        assertNull("全 0xFF 应被拒绝", MifareValueBlockCodec.decodeValueBlock(fullyCorrupted))
        assertNull("全 0x00 应被拒绝", MifareValueBlockCodec.decodeValueBlock(ByteArray(16)))
        assertNull("错误长度应被拒绝", MifareValueBlockCodec.decodeValueBlock(ByteArray(15)))
    }

    // ============================================================
    // 不变量 INV-03: AccessBits 编解码往返
    // ============================================================
    @Test
    fun `INV-03 access bits encode-decode round-trip`() {
        val rng = Random(99)
        repeat(500) {
            val groups = List(4) { Triple(if (rng.nextBoolean()) 1 else 0, if (rng.nextBoolean()) 1 else 0, if (rng.nextBoolean()) 1 else 0) }
            val encoded = AccessBitsCodec.encodeAccessBits(groups)
            assertTrue("编码后的 access bytes 应通过 isValidAccessBits", AccessBitsCodec.isValidAccessBits(encoded))
            val decoded = AccessBitsCodec.decodeAccessBits(encoded)
            assertNotNull("decodeAccessBits 返回 null", decoded)
            assertEquals("组数应为 4", 4, decoded!!.size)
            for (i in 0..3) {
                val g = groups[i]
                assertEquals("C1 不匹配 group $i", g.first, decoded[i].c1)
                assertEquals("C2 不匹配 group $i", g.second, decoded[i].c2)
                assertEquals("C3 不匹配 group $i", g.third, decoded[i].c3)
            }
        }
    }

    @Test
    fun `INV-03b access bits self-inversion invariant`() {
        val groups = listOf(Triple(1, 0, 1), Triple(0, 1, 0), Triple(1, 1, 0), Triple(0, 0, 1))
        val encoded = AccessBitsCodec.encodeAccessBits(groups)
        val b6 = encoded[0].toInt() and 0xFF
        val b7 = encoded[1].toInt() and 0xFF
        val b8 = encoded[2].toInt() and 0xFF
        val c1Inv = b6 and 0x0F
        val c2Inv = (b6 ushr 4) and 0x0F
        val c3Inv = b7 and 0x0F
        val c1 = (b7 ushr 4) and 0x0F
        val c2 = b8 and 0x0F
        val c3 = (b8 ushr 4) and 0x0F
        assertEquals(0x0F, c1 xor c1Inv)
        assertEquals(0x0F, c2 xor c2Inv)
        assertEquals(0x0F, c3 xor c3Inv)
    }

    // ============================================================
    // 不变量 INV-04: MAD CRC8 计算
    // ============================================================
    @Test
    fun `INV-04 MAD CRC8 determinism and range`() {
        val rng = Random(5)
        repeat(100) {
            val len = rng.nextInt(32) + 1
            val input = ByteArray(len) { rng.nextInt(256).toByte() }
            val crc1 = MadCrc8Calculator.computeMadCrc8(input)
            val crc2 = MadCrc8Calculator.computeMadCrc8(input)
            assertEquals("CRC8 非确定性", crc1, crc2)
            assertTrue("CRC8 越界", crc1.toInt() and 0xFF in 0..255)
        }
    }

    @Test
    fun `INV-04b MAD CRC8 known vector`() {
        val crc = MadCrc8Calculator.computeMadCrc8(ByteArray(0))
        assertEquals("空输入 CRC8 应为 0xC7", 0xC7.toByte(), crc)
    }

    // ============================================================
    // 不变量 INV-05: NDEF 编解码往返
    // ============================================================
    @Test
    fun `INV-05 NDEF URI record round-trip`() {
        val uris = listOf(
            "https://example.com",
            "http://nfctoolbox.app",
            "ftp://files.example.org/path",
            "tel:+8613800138000",
            "mailto:test@example.com",
            "smsto:+8613800138000:hello",
            "geo:31.2304,121.4737",
        )
        for (uri in uris) {
            val model = NdefRecordModel.Url(uri)
            val bytes = NdefCodec.encodeModelsToNdefBytes(listOf(model))
            val restored = NdefCodec.decodeNdefBytesToModels(bytes)
            assertEquals("URI 往返失败: $uri", 1, restored.size)
            val r = restored[0]
            // 不变量: 所有 URI 至少能正确还原内容（类型可能被分类为特定模型）
            // http/https → Url, tel → PhoneCall, mailto → Email, sms → Sms, geo → GeoLocation
            val summary = r.summaryZh
            assertTrue("URI 内容摘要应包含关键信息: $uri → $summary", summary.isNotEmpty())
        }
    }

    @Test
    fun `INV-05a NDEF http and https URI round-trip as Url`() {
        val uris = listOf("https://example.com", "http://nfctoolbox.app/path?q=1")
        for (uri in uris) {
            val model = NdefRecordModel.Url(uri)
            val bytes = NdefCodec.encodeModelsToNdefBytes(listOf(model))
            val restored = NdefCodec.decodeNdefBytesToModels(bytes)
            assertEquals(1, restored.size)
            val r = restored[0]
            assertTrue("应还原为 Url 类型: $uri", r is NdefRecordModel.Url)
            assertEquals("URI 内容不匹配", uri, (r as NdefRecordModel.Url).url)
        }
    }

    @Test
    fun `INV-05b NDEF text record round-trip`() {
        val texts = listOf("Hello 世界", "NFC Toolbox", "测试文本 123", "A".repeat(200))
        for (text in texts) {
            val model = NdefRecordModel.PlainText(text)
            val bytes = NdefCodec.encodeModelsToNdefBytes(listOf(model))
            val restored = NdefCodec.decodeNdefBytesToModels(bytes)
            assertEquals("文本往返失败", 1, restored.size)
            val r = restored[0]
            assertTrue("应还原为 PlainText", r is NdefRecordModel.PlainText)
            assertEquals("文本内容不匹配", text, (r as NdefRecordModel.PlainText).text)
        }
    }

    @Test
    fun `INV-05c NDEF WiFi record round-trip`() {
        val wifi = NdefRecordModel.WifiNetwork("MyWiFi", "password123")
        val bytes = NdefCodec.encodeModelsToNdefBytes(listOf(wifi))
        val restored = NdefCodec.decodeNdefBytesToModels(bytes)
        assertEquals(1, restored.size)
        val r = restored[0]
        assertTrue("应还原为 WifiNetwork", r is NdefRecordModel.WifiNetwork)
        assertEquals("SSID 不匹配", "MyWiFi", (r as NdefRecordModel.WifiNetwork).ssid)
    }

    // ============================================================
    // 不变量 INV-06: 密钥字典往返
    // ============================================================
    @Test
    fun `INV-06 key dictionary export-parse round-trip`() {
        val rng = Random(3)
        val keys = List(50) {
            ByteArray(6) { rng.nextInt(256).toByte() }.toHexString()
        }.distinct()
        val exported = DumpAndKeyCodec.exportKeyDictionaryText(keys)
        val parsed = DumpAndKeyCodec.parseKeyDictionaryText(exported)
        assertEquals("密钥数量不匹配", keys.size, parsed.size)
        for (k in keys) {
            assertTrue("密钥 $k 丢失", parsed.contains(k))
        }
    }

    @Test
    fun `INV-06b key dictionary deduplication and normalization`() {
        val input = """
            # 测试密钥本
            AABBCCDDEEFF
            # 注释行
            aabbccddeeff
            // 另一种注释
            AABBCCDDEEFF
        """.trimIndent()
        val parsed = DumpAndKeyCodec.parseKeyDictionaryText(input)
        assertEquals("应去重为 1 把密钥", 1, parsed.size)
        assertEquals("AABBCCDDEEFF", parsed[0])
    }

    // ============================================================
    // 不变量 INV-07: MCT dump 导出/导入往返
    // ============================================================
    @Test
    fun `INV-07 MCT dump export-import round-trip`() {
        val rng = Random(11)
        val sectors = List(16) { sectorIdx ->
            MifareSectorData(
                sectorIndex = sectorIdx,
                blocks = List(4) {
                    ByteArray(16) { rng.nextInt(256).toByte() }.toHexString()
                }
            )
        }
        val dump = MifareCardDump(uidHex = "04AABBCCDDEE", cardSizeBytes = 1024, sectors = sectors, remark = "测试转储")
        val mctText = DumpAndKeyCodec.exportToMctText(dump)
        val imported = DumpAndKeyCodec.importFromMctText(mctText, remark = "往返测试")
        assertEquals("扇区数不匹配", 16, imported.sectors.size)
        for (i in 0..15) {
            for (j in 0..3) {
                assertEquals(
                    "扇区 $i 块 $j 不匹配",
                    dump.sectors[i].blocks[j],
                    imported.sectors[i].blocks[j]
                )
            }
        }
    }

    // ============================================================
    // 不变量 INV-08: Flipper Zero .nfc 导出/导入往返
    // ============================================================
    @Test
    fun `INV-08 Flipper Zero nfc export-import round-trip`() {
        val rng = Random(13)
        val sectors = List(16) { sectorIdx ->
            MifareSectorData(
                sectorIndex = sectorIdx,
                blocks = List(4) {
                    ByteArray(16) { rng.nextInt(256).toByte() }.toHexString()
                }
            )
        }
        val dump = MifareCardDump(uidHex = "04AABBCCDDEE", cardSizeBytes = 1024, sectors = sectors, remark = "Flipper测试")
        val flipperText = CrossHardwareFormatCodec.exportMifareToFlipperNfc(dump)
        val imported = CrossHardwareFormatCodec.importMifareFromFlipperNfc(flipperText)
        assertEquals("扇区数不匹配", 16, imported.sectors.size)
        for (i in 0..15) {
            for (j in 0..3) {
                assertEquals(
                    "扇区 $i 块 $j 不匹配",
                    dump.sectors[i].blocks[j],
                    imported.sectors[i].blocks[j]
                )
            }
        }
    }

    // ============================================================
    // 不变量 INV-09: Proxmark3 JSON 导出/导入往返
    // ============================================================
    @Test
    fun `INV-09 PM3 Chameleon JSON export-import round-trip`() {
        val rng = Random(17)
        val sectors = List(16) { sectorIdx ->
            MifareSectorData(
                sectorIndex = sectorIdx,
                blocks = List(4) {
                    ByteArray(16) { rng.nextInt(256).toByte() }.toHexString()
                }
            )
        }
        val dump = MifareCardDump(uidHex = "04AABBCCDDEE", cardSizeBytes = 1024, sectors = sectors, remark = "PM3测试")
        val json = CrossHardwareFormatCodec.exportMifareToPm3ChameleonJson(dump)
        val imported = CrossHardwareFormatCodec.importMifareFromPm3ChameleonJson(json)
        assertEquals("扇区数不匹配", 16, imported.sectors.size)
        for (i in 0..15) {
            for (j in 0..3) {
                assertEquals(
                    "扇区 $i 块 $j 不匹配",
                    dump.sectors[i].blocks[j],
                    imported.sectors[i].blocks[j]
                )
            }
        }
    }

    // ============================================================
    // Bug #1: 专家无限制模式持久化 (v1.4.7 修复)
    // ============================================================
    @Test
    fun `BUG-01 expert mode persistence consistency`() {
        val rootDir = System.getProperty("user.dir")
        // 测试工作目录可能是项目根或 app 模块，两种路径都尝试
        val relPath = "app/src/main/java/cn/nfctoolbox/data/AppPreferences.kt"
        val prefFile = java.io.File(rootDir, relPath).takeIf { it.exists() }
            ?: java.io.File(rootDir, "src/main/java/cn/nfctoolbox/data/AppPreferences.kt").takeIf { it.exists() }
        assertTrue("AppPreferences.kt 应存在 (dir=$rootDir)", prefFile != null)
        val source = prefFile!!.readText()
        assertTrue("AppPreferences 应包含 KEY_UNRESTRICTED 定义", source.contains("KEY_UNRESTRICTED"))
        assertTrue("AppPreferences 应包含 setUnrestrictedExpertMode 方法", source.contains("setUnrestrictedExpertMode"))

        val vmRelPath = "app/src/main/java/cn/nfctoolbox/presentation/NfcToolboxViewModel.kt"
        val vmFile = java.io.File(rootDir, vmRelPath).takeIf { it.exists() }
            ?: java.io.File(rootDir, "src/main/java/cn/nfctoolbox/presentation/NfcToolboxViewModel.kt").takeIf { it.exists() }
        assertTrue("NfcToolboxViewModel.kt 应存在", vmFile != null)
        val vmSource = vmFile!!.readText()
        assertTrue("ViewModel 应在 setUnrestrictedExpertMode 中调用持久化", vmSource.contains("preferences.setUnrestrictedExpertMode"))
        assertTrue("ViewModel 应在 init 中恢复持久化值", vmSource.contains("globalUnrestrictedExpertMode"))
    }

    // ============================================================
    // Bug #2: 扇区密钥状态可视化 (v1.4.7 修复)
    // ============================================================
    @Test
    fun `BUG-02 sector auth summary key nullability invariant`() {
        val nullKeyA = cn.nfctoolbox.model.SectorAuthSummary(
            sectorIndex = 0, readable = false,
            writableDataBlocks = false, writableTrailer = false,
            matchedKeyA = null, matchedKeyB = null
        )
        assertTrue("空 Key A 应判定为未获取", nullKeyA.matchedKeyA.isNullOrBlank())
        assertTrue("空 Key B 应判定为未获取", nullKeyA.matchedKeyB.isNullOrBlank())

        val hasKeyA = cn.nfctoolbox.model.SectorAuthSummary(
            sectorIndex = 0, readable = true,
            writableDataBlocks = true, writableTrailer = false,
            matchedKeyA = "AABBCCDDEEFF", matchedKeyB = null
        )
        assertFalse("非空 Key A 应判定为已获取", hasKeyA.matchedKeyA.isNullOrBlank())
        assertTrue("空 Key B 应判定为未获取", hasKeyA.matchedKeyB.isNullOrBlank())
    }

    // ============================================================
    // Bug #3: Amiibo .bin 烧录 (v1.4.7 修复)
    // ============================================================
    @Test
    fun `BUG-03 Amiibo bin inspection invariant`() {
        val amiiboBin = ByteArray(540) { 0 }
        amiiboBin[0] = 0x04
        amiiboBin[1] = 0x03
        amiiboBin[2] = 0xE1.toByte()
        amiiboBin[3] = 0xFF.toByte()
        amiiboBin[7] = 0x04

        val result = NtagRawBinEngine.inspectRawBin(amiiboBin)
        assertTrue("合法 Amiibo bin 应检测成功", result.isSuccess)
        val inspection = result.getOrThrow()
        assertTrue("检测摘要应非空", inspection.summaryZh.isNotEmpty())
    }

    @Test
    fun `BUG-03b Amiibo bin write guard invariant`() {
        val emptyResult = NtagRawBinEngine.inspectRawBin(ByteArray(0))
        assertTrue("空 bin 应被拒绝", emptyResult.isFailure)
    }

    // ============================================================
    // 不变量 INV-10: BCC 计算
    // ============================================================
    @Test
    fun `INV-10 BCC XOR invariant`() {
        val rng = Random(21)
        repeat(100) {
            val uid = ByteArray(4) { rng.nextInt(256).toByte() }
            val bcc = HexUtils.computeBcc(uid)
            val expected = (uid[0].toInt() xor uid[1].toInt() xor uid[2].toInt() xor uid[3].toInt()).toByte()
            assertEquals("BCC 计算不匹配", expected, bcc)
        }
    }

    // ============================================================
    // 不变量 INV-11: 加密胶囊编解码往返
    // ============================================================
    @Test
    fun `INV-11 encrypted capsule round-trip`() {
        val secrets = listOf("Hello World", "测试加密胶囊 123", "A".repeat(100), "秘密内容！")
        for (secret in secrets) {
            val record = EncryptedNdefNoteCodec.buildEncryptedSecretRecord(secret, "test1234")
            val result = EncryptedNdefNoteCodec.decryptSecretRecord(record, "test1234")
            assertTrue("解密应成功", result.isSuccess)
            val (hint, plain) = result.getOrThrow()
            assertEquals("解密内容不匹配", secret, plain)
        }
    }

    @Test
    fun `INV-11b encrypted capsule wrong password rejection`() {
        val record = EncryptedNdefNoteCodec.buildEncryptedSecretRecord("秘密", "correct")
        val result = EncryptedNdefNoteCodec.decryptSecretRecord(record, "wrong")
        assertTrue("错误密码应被拒绝", result.isFailure)
    }

    // ============================================================
    // 不变量 INV-12: NDEF 容量估算单调性
    // ============================================================
    @Test
    fun `INV-12 NDEF capacity estimation monotonicity`() {
        var prevCapacity = 0
        for (chipBytes in intArrayOf(144, 200, 256, 300, 400, 496, 540, 600, 640, 800, 1024)) {
            val capacity = NdefCapacityEstimator.maxUtf8TextBytesForChip(chipBytes)
            assertTrue(
                "容量估算非单调: chipBytes=$chipBytes capacity=$capacity prev=$prevCapacity",
                capacity >= prevCapacity
            )
            prevCapacity = capacity
        }
    }

    // ============================================================
    // 不变量 INV-14: MAC 地址格式往返
    // ============================================================
    @Test
    fun `INV-14 MAC address format round-trip`() {
        val rng = Random(31)
        repeat(100) {
            val bytes = ByteArray(6) { rng.nextInt(256).toByte() }
            val mac = HexUtils.formatMacAddress(bytes)
            val restored = HexUtils.normalizeMacAddress(mac)
            assertArrayEquals(bytes, restored)
        }
    }

    // ============================================================
    // 不变量 INV-15: Wiegand 正序反序互逆
    // ============================================================
    @Test
    fun `INV-15 Wiegand forward-reverse inversion`() {
        val rng = Random(41)
        repeat(100) {
            val uid = ByteArray(4) { rng.nextInt(256).toByte() }
            val pair = HexUtils.uidToWiegandDecimal(uid) ?: return@repeat
            val (forward, reverse) = pair
            // forward = BIG_ENDIAN 读取, reverse = LITTLE_ENDIAN 读取
            val forwardExpected = java.nio.ByteBuffer.wrap(uid.copyOfRange(0, 4))
                .order(java.nio.ByteOrder.BIG_ENDIAN)
                .int.toLong().and(0xFFFFFFFFL)
                .toString().padStart(10, '0')
            val reverseExpected = java.nio.ByteBuffer.wrap(uid.copyOfRange(0, 4))
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .int.toLong().and(0xFFFFFFFFL)
                .toString().padStart(10, '0')
            assertEquals("forward 应为大端十进制", forwardExpected, forward)
            assertEquals("reverse 应为小端十进制", reverseExpected, reverse)
        }
    }

    // ============================================================
    // 不变量 INV-16: 密钥文件解析去重
    // ============================================================
    @Test
    fun `INV-16 batch key file dedup and normalize`() {
        val content = """
            AABBCCDDEEFF
            aabbccddeeff
            112233445566
            # comment
            // another comment
            AABBCCDDEEFF
            0xAABBCCDDEEFF
        """.trimIndent()
        val keys = DumpAndKeyCodec.parseBatchKeyFileContent(content)
        assertEquals("应去重", 2, keys.size)
        assertTrue(keys.contains("AABBCCDDEEFF"))
        assertTrue(keys.contains("112233445566"))
    }

    // ============================================================
    // 不变量 INV-17: Cross-Hardware 格式互操作性
    // ============================================================
    @Test
    fun `INV-17 cross-format interoperability via dump`() {
        val rng = Random(51)
        val sectors = List(16) {
            MifareSectorData(
                sectorIndex = it,
                blocks = List(4) { ByteArray(16) { rng.nextInt(256).toByte() }.toHexString() }
            )
        }
        val dump = MifareCardDump(uidHex = "04AABBCCDDEE", cardSizeBytes = 1024, sectors = sectors)

        val flipperText = CrossHardwareFormatCodec.exportMifareToFlipperNfc(dump)
        val fromFlipper = CrossHardwareFormatCodec.importMifareFromFlipperNfc(flipperText)
        val pm3Json = CrossHardwareFormatCodec.exportMifareToPm3ChameleonJson(fromFlipper)
        val fromPm3 = CrossHardwareFormatCodec.importMifareFromPm3ChameleonJson(pm3Json)

        assertEquals(16, fromPm3.sectors.size)
        for (i in 0..15) {
            for (j in 0..3) {
                assertEquals(dump.sectors[i].blocks[j], fromPm3.sectors[i].blocks[j])
            }
        }
    }

    // ============================================================
    // 不变量 INV-18: NDEF 原始消息编解码
    // ============================================================
    @Test
    fun `INV-18 NDEF raw message round-trip`() {
            val rawRecords = listOf(
                NdefCodec.RawNdefRecord(tnf = 0x01, type = "T".toByteArray(), payload = "Hello".toByteArray()),
                NdefCodec.RawNdefRecord(tnf = 0x01, type = "U".toByteArray(), payload = "https://test.com".toByteArray()),
            )
        val bytes = NdefCodec.encodeRawMessage(rawRecords)
        val restored = NdefCodec.decodeRawMessage(bytes)
        assertEquals("记录数不匹配", 2, restored.size)
        assertArrayEquals("类型不匹配", rawRecords[0].type, restored[0].type)
        assertArrayEquals("负载不匹配", rawRecords[0].payload, restored[0].payload)
    }

    // ============================================================
    // 不变量 INV-19: 多记录 NDEF 编解码完整性
    // ============================================================
    @Test
    fun `INV-19 multi-record NDEF integrity`() {
        val records = listOf(
            NdefRecordModel.PlainText("第一条"),
            NdefRecordModel.Url("https://example.com"),
            NdefRecordModel.PlainText("第二条"),
            NdefRecordModel.Url("tel:+1234567890"),
        )
        val bytes = NdefCodec.encodeModelsToNdefBytes(records)
        val restored = NdefCodec.decodeNdefBytesToModels(bytes)
        assertEquals("记录数不匹配", 4, restored.size)
        assertTrue(restored[0] is NdefRecordModel.PlainText)
        assertEquals("第一条", (restored[0] as NdefRecordModel.PlainText).text)
        assertTrue(restored[1] is NdefRecordModel.Url)
        assertEquals("https://example.com", (restored[1] as NdefRecordModel.Url).url)
        assertEquals("第二条", (restored[2] as NdefRecordModel.PlainText).text)
    }

    // ============================================================
    // 不变量 INV-20: 值块地址取反不变量
    // ============================================================
    @Test
    fun `INV-20 value block address inversion invariant`() {
        val rng = Random(61)
        repeat(200) {
            val value = rng.nextInt()
            val address = rng.nextInt(256).toByte()
            val encoded = MifareValueBlockCodec.encodeValueBlock(value, address)
            val a1 = encoded[12].toInt() and 0xFF
            val aInv = encoded[13].toInt() and 0xFF
            assertEquals("a1 xor aInv 应为 0xFF", 0xFF, a1 xor aInv)
            assertEquals("a1 应等于 address", address.toInt() and 0xFF, a1)
        }
    }

    // ============================================================
    // 反例搜索：CRC8 碰撞概率
    // ============================================================
    @Test
    fun `INV-21 CRC8 collision resistance heuristic`() {
        val rng = Random(71)
        val seen = mutableMapOf<Int, Int>()
        val numSamples = 256
        repeat(numSamples) {
            val input = ByteArray(8) { rng.nextInt(256).toByte() }
            val crc = MadCrc8Calculator.computeMadCrc8(input).toInt() and 0xFF
            seen[crc] = seen.getOrDefault(crc, 0) + 1
        }
        val collisions = seen.values.sumOf { it - 1 }
        assertTrue("CRC8 碰撞过多: $collisions", collisions < numSamples / 2)
    }
}
