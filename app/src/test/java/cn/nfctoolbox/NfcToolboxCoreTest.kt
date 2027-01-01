package cn.nfctoolbox

import cn.nfctoolbox.cardops.*
import cn.nfctoolbox.core.AccessCardNumberCodec
import cn.nfctoolbox.core.Crc14443
import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.data.*
import cn.nfctoolbox.domain.*
import cn.nfctoolbox.external.*
import cn.nfctoolbox.model.*
import cn.nfctoolbox.nfc.*
import cn.nfctoolbox.protocol.*
import cn.nfctoolbox.root.CardEmulationHceService
import cn.nfctoolbox.root.NfcConfigPatcher
import cn.nfctoolbox.root.RawNciProtocolCodec
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalTime

class NfcToolboxCoreTest {

    @Test
    fun `01 test UID BCC Wiegand and ISO14443 CRC_A`() {
        val uid = "12345678".hexToByteArray()
        assertEquals(0x08.toByte(), HexUtils.computeBcc(uid))
        val (forward10D, reverse10D) = HexUtils.uidToWiegandDecimal(uid)!!
        assertEquals("0305419896", forward10D)
        assertEquals("2018915346", reverse10D)

        val crc = Crc14443.computeCrcA(byteArrayOf(0x30, 0x00))
        assertEquals("02A8", crc.toHexString())
    }

    @Test
    fun `02 test all NDEF record types round-trip encode and decode`() {
        val inputModels = listOf(
            NdefRecordModel.PlainText("你好 NFC 万能工具箱", "zh-CN"),
            NdefRecordModel.Url("https://www.bilibili.com/video/BV1GJ411x7h7"),
            NdefRecordModel.PhoneCall("+8613800138000"),
            NdefRecordModel.Sms("10086", "查询余额"),
            NdefRecordModel.Email("dev@example.com", "测试邮件", "你好世界"),
            NdefRecordModel.GeoLocation(31.2304, 121.4737, "上海人民广场"),
            NdefRecordModel.WifiNetwork("Xiaomi_5G", "Pass123456!", WifiAuthType.WPA2_PSK, WifiEncryptionType.AES),
            NdefRecordModel.BluetoothPairing("AA:BB:CC:11:22:33", "Xiaomi Buds 5", isBle = false),
            NdefRecordModel.ContactVCard("李四", "13900001111", "开源社区", "架构师", "lisi@example.com", isBusinessCard = true),
            NdefRecordModel.SmartPoster("https://music.163.com", "网易云唱片", "zh-CN", SmartPosterAction.DO_ACTION),
            NdefRecordModel.ExternalType("xiaomi.com", "miconnect", "4D49020101", isHex = true),
            NdefRecordModel.AppLaunch("com.netease.cloudmusic", customSchemeUri = null, includeAar = true)
        )

        val rawBytes = NdefCodec.encodeModelsToNdefBytes(inputModels)
        assertTrue(rawBytes.isNotEmpty())

        val decoded = NdefCodec.decodeNdefBytesToModels(rawBytes)
        assertEquals(inputModels.size, decoded.size)

        assertEquals("你好 NFC 万能工具箱", (decoded[0] as NdefRecordModel.PlainText).text)
        assertEquals("https://www.bilibili.com/video/BV1GJ411x7h7", (decoded[1] as NdefRecordModel.Url).url)
        assertEquals("+8613800138000", (decoded[2] as NdefRecordModel.PhoneCall).phoneNumber)
        assertEquals("查询余额", (decoded[3] as NdefRecordModel.Sms).message)
        assertEquals("测试邮件", (decoded[4] as NdefRecordModel.Email).subject)
        assertEquals("上海人民广场", (decoded[5] as NdefRecordModel.GeoLocation).label)

        val wifi = decoded[6] as NdefRecordModel.WifiNetwork
        assertEquals("Xiaomi_5G", wifi.ssid)
        assertEquals("Pass123456!", wifi.password)
        assertEquals(WifiAuthType.WPA2_PSK, wifi.authType)

        val bt = decoded[7] as NdefRecordModel.BluetoothPairing
        assertEquals("AA:BB:CC:11:22:33", bt.macAddress)
        assertEquals("Xiaomi Buds 5", bt.deviceName)

        val card = decoded[8] as NdefRecordModel.ContactVCard
        assertEquals("李四", card.fullName)
        assertEquals("开源社区", card.organization)

        val sp = decoded[9] as NdefRecordModel.SmartPoster
        assertEquals("网易云唱片", sp.title)
        assertEquals("https://music.163.com", sp.uri)
    }

    @Test
    fun `03 test Mifare Classic AccessBits MRU suspend scan CUID Block0 rewrite and MAD CRC8`() = runBlocking {
        assertTrue(AccessBitsCodec.isValidAccessBits(AccessBitsCodec.FACTORY_DEFAULT_ACCESS_BYTES))
        assertTrue(AccessBitsCodec.isValidAccessBits(AccessBitsCodec.KEYB_PROTECTED_WRITE_ACCESS_BYTES))
        assertTrue(AccessBitsCodec.isValidAccessBits(AccessBitsCodec.READ_ONLY_LOCKED_ACCESS_BYTES))

        val userK = "A1B2C3D4E5F6"
        val simM1 = SimulatedMifare1KTagHandle("11223344".hexToByteArray(), initialTrailerKey6 = userK.hexToByteArray())
        val inspector = TagInspector()
        val report = inspector.inspect(simM1, knownKeysHex = listOf(userK), cardAlias = "小区大门卡")
        assertEquals(TagFamily.MIFARE_CLASSIC_1K, report.tagFamily)
        assertEquals("11:22:33:44", report.uidColonHex)
        assertEquals(16, report.sectorAuthSummaries.size)
        assertTrue(report.isEmptyCard)

        // 验证全代系魔术白卡无损探测（Gen1a / Gen2 CUID / Gen3 APDU / 原厂锁死卡）
        assertEquals(MagicCardGeneration.GEN2_CUID_DIRECT, MagicCardOps.detectMagicCardGeneration(simM1, listOf(userK)))
        assertEquals(
            MagicCardGeneration.GEN1A_UID_BACKDOOR,
            MagicCardOps.detectMagicCardGeneration(SimulatedMifare1KTagHandle(allowCuidBlock0Write = false, allowGen1aBackdoor = true))
        )
        assertEquals(
            MagicCardGeneration.GEN3_APDU_MAGIC,
            MagicCardOps.detectMagicCardGeneration(SimulatedMifare1KTagHandle(allowCuidBlock0Write = false, allowGen3Apdu = true))
        )
        assertEquals(
            MagicCardGeneration.STANDARD_LOCKED_M1,
            MagicCardOps.detectMagicCardGeneration(SimulatedMifare1KTagHandle(allowCuidBlock0Write = false), listOf(userK))
        )

        val engine = MifareClassicEngine()
        assertTrue(engine.writeBlock0MagicUid(simM1, "AABBCCDD".hexToByteArray(), knownKeysHex = listOf(userK)).isSuccess)
        assertEquals("AABBCCDD", simM1.uid.toHexString())

        // 加密第 2 扇区并测试带实时进度的协程异步读卡 (MRU Key Cache)
        assertTrue(engine.configureSectorSecurity(simM1, 2, userK, "CAFEBABE0102", "112233445566").isSuccess)
        val dump1 = engine.readFullDumpSuspend(simM1, listOf(userK, "CAFEBABE0102", "112233445566")).getOrThrow()
        assertEquals(16, engine.scanProgress.value.matchedSectorsCount)
        assertFalse(engine.scanProgress.value.running)

        val mctText = DumpAndKeyCodec.exportToMctText(dump1)
        val reimported = DumpAndKeyCodec.importFromMctText(mctText)
        assertEquals(0, DumpAndKeyCodec.compareDumps(dump1, reimported).size)

        // 验证 NXP AN10787 MAD CRC-8 标准计算与 NDEF 格式化写入（全程由用户传入配置密钥，零内置默认密钥）
        val simBlankM1 = SimulatedMifare1KTagHandle("55667788".hexToByteArray(), initialTrailerKey6 = userK.hexToByteArray())
        val formattedSectors = engine.formatMifareClassicForNdef(simBlankM1, currentKeyHex = userK).getOrThrow()
        assertEquals(15, formattedSectors)
        val formattedDump = engine.readFullDump(simBlankM1, listOf(userK)).getOrThrow()
        val b1 = formattedDump.sectors[0].blocks[1]!!.hexToByteArray()
        val b2 = formattedDump.sectors[0].blocks[2]!!.hexToByteArray()
        val expectedMadCrc = MadCrc8Calculator.computeMadCrc8(b1.copyOfRange(1, 16) + b2)
        assertEquals(expectedMadCrc, b1[0])
    }

    @Test
    fun `04 test Mifare Classic Value Block hardware increment decrement transfer`() {
        val encodedNeg = MifareValueBlockCodec.encodeValueBlock(-250, 0x05)
        val decodedNeg = MifareValueBlockCodec.decodeValueBlock(encodedNeg)!!
        assertEquals(-250, decodedNeg.value)
        assertEquals(0x05.toByte(), decodedNeg.address)

        // 全零空块绝不能误判为值块
        assertNull(MifareValueBlockCodec.decodeValueBlock(ByteArray(16)))

        val userK = "123456ABCDEF"
        val simM1 = SimulatedMifare1KTagHandle(initialTrailerKey6 = userK.hexToByteArray())
        val engine = MifareClassicEngine()
        // 初始化第 3 扇区块 0 为 1000，充值 +250 -> 1250，再扣减 -400 -> 850
        assertEquals(1000, engine.operateValueBlock(simM1, 3, 0, userK, initNewValue = 1000).getOrThrow())
        assertEquals(1250, engine.operateValueBlock(simM1, 3, 0, userK, deltaIncrement = 250).getOrThrow())
        assertEquals(850, engine.operateValueBlock(simM1, 3, 0, userK, deltaIncrement = -400).getOrThrow())
    }

    @Test
    fun `05 test RollingCode anti-brick static and before-after swipe auditor`() {
        val userK = "8899AABBCCDD"
        val simM1 = SimulatedMifare1KTagHandle("DEADBEEF".hexToByteArray(), initialTrailerKey6 = userK.hexToByteArray())
        val engine = MifareClassicEngine()
        val blankDump = engine.readFullDump(simM1, listOf(userK)).getOrThrow()
        val staticSafe = RollingCodeAuditor.auditSingleCardDump(blankDump)
        assertEquals(RollingRiskLevel.SAFE_STATIC_UID, staticSafe.riskLevel)

        // 刷卡前后一致 -> 排除滚动码
        val sameAudit = RollingCodeAuditor.auditBeforeAndAfterSwipe(blankDump, blankDump)
        assertEquals(RollingRiskLevel.SAFE_STATIC_UID, sameAudit.riskLevel)

        // 模拟门禁读头在刷卡时将扇区 3 计数值自增 1
        engine.operateValueBlock(simM1, 3, 0, userK, initNewValue = 88).getOrThrow()
        val dumpBeforeSwipe = engine.readFullDump(simM1, listOf(userK)).getOrThrow()
        assertEquals(RollingRiskLevel.HIGH_DYNAMIC_SUSPECTED, RollingCodeAuditor.auditSingleCardDump(dumpBeforeSwipe).riskLevel)

        engine.operateValueBlock(simM1, 3, 0, userK, deltaIncrement = 1).getOrThrow()
        val dumpAfterSwipe = engine.readFullDump(simM1, listOf(userK)).getOrThrow()
        val swipeAudit = RollingCodeAuditor.auditBeforeAndAfterSwipe(dumpBeforeSwipe, dumpAfterSwipe)
        assertEquals(RollingRiskLevel.CONFIRMED_ROLLING_CODE, swipeAudit.riskLevel)
        assertEquals(1, swipeAudit.changedBlocksAfterSwipe.size)
    }

    @Test
    fun `06 test Transit and Finance CPU Card Reader T-Union balance city and transactions`() {
        val simTransit = SimulatedTUnionTransitTagHandle(balanceCents = 3580)
        val transitInfo = TransitAndFinanceCardReader.readTransitOrFinanceCard(simTransit.isoDep())
        assertNotNull(transitInfo)
        assertTrue(transitInfo!!.cardBrandZh.contains("交通联合"))
        assertTrue(transitInfo.cityNameZh.contains("上海"))
        assertEquals(3580, transitInfo.balanceCents)
        assertEquals("¥35.80", transitInfo.balanceYuanFormatted)
        assertEquals("2024-01-01", transitInfo.issueDate)
        assertEquals("2034-01-01", transitInfo.expiryDate)
        assertEquals(2, transitInfo.recentTransactions.size)
        assertEquals(400, transitInfo.recentTransactions[0].amountCents)

        // 验证 TagInspector 一站式整合交通卡只读报告
        val report = TagInspector().inspect(simTransit)
        assertEquals(TagFamily.CHINA_TRANSIT_CPU, report.tagFamily)
        assertNotNull(report.transitCardInfo)
        assertEquals(3580, report.transitCardInfo!!.balanceCents)
    }

    @Test
    fun `07 test ISO15693 NfcV inspection block write lock and NTAG215 counter plus ASCII Mirror`() {
        // 1. ISO15693 (ICODE SLIX)
        val simNfcV = SimulatedNfcVTagHandle()
        val sysInfo = VicinityFeliCaDesfireEngine.readIso15693SystemInfo(simNfcV).getOrThrow()
        assertEquals(28, sysInfo.blockCount)
        assertEquals(4, sysInfo.bytesPerBlock)
        assertEquals(112, sysInfo.totalCapacityBytes)

        assertTrue(VicinityFeliCaDesfireEngine.writeIso15693SingleBlock(simNfcV, 2, "CAFEBABE".hexToByteArray()).isSuccess)
        val readBlocks = VicinityFeliCaDesfireEngine.readIso15693Blocks(simNfcV, 2, 1).getOrThrow()
        assertEquals("CAFEBABE", readBlocks.single().second)
        assertTrue(VicinityFeliCaDesfireEngine.lockIso15693SingleBlock(simNfcV, 2).isSuccess)
        assertTrue(VicinityFeliCaDesfireEngine.writeIso15693SingleBlock(simNfcV, 2, "00000000".hexToByteArray()).isFailure)

        val vReport = TagInspector().inspect(simNfcV)
        assertEquals(TagFamily.ISO15693_VICINITY, vReport.tagFamily)
        assertEquals(112, vReport.memoryInfo.totalBytes)

        // 2. NTAG215 24-bit 硬件刷卡计数器 + 硬件 UID/Counter ASCII Mirror + 密码设置与解除
        val simNtag = SimulatedNtag215TagHandle(hardwareCounter24Bit = 42)
        val ulEngine = UltralightNtagEngine()
        assertEquals(42, ulEngine.readHardwareCounter(simNtag))

        val mirrorMsg = ulEngine.writeUrlWithHardwareAsciiMirror(simNtag, "https://nfc.demo/check?m=").getOrThrow()
        assertTrue(mirrorMsg.contains("镜像起始页="))

        val ntagReport = TagInspector().inspect(simNtag)
        assertEquals(TagFamily.NTAG_215, ntagReport.tagFamily)
        assertEquals(42, ntagReport.ntagHardwareCounter)

        assertTrue(ulEngine.configureNtagPassword(simNtag, "31323334".hexToByteArray(), startProtectedPage = 4).isSuccess)
        assertTrue(TagInspector().inspect(simNtag).isPasswordProtected)
        assertTrue(ulEngine.clearNtagPassword(simNtag, "31323334".hexToByteArray()).isSuccess)
        assertFalse(TagInspector().inspect(simNtag).isPasswordProtected)
    }

    @Test
    fun `08 test Cross-Hardware Flipper Zero nfc and Proxmark3 ChameleonUltra json codecs`() {
        val userK = "010203040506"
        val simM1 = SimulatedMifare1KTagHandle("A1B2C3D4".hexToByteArray(), initialTrailerKey6 = userK.hexToByteArray())
        val engine = MifareClassicEngine()
        engine.operateValueBlock(simM1, 1, 0, userK, initNewValue = 520).getOrThrow()
        val origDump = engine.readFullDump(simM1, listOf(userK)).getOrThrow()

        // Flipper Zero .nfc v4 双向无损转换
        val flipperText = CrossHardwareFormatCodec.exportMifareToFlipperNfc(origDump)
        assertTrue(flipperText.startsWith("Filetype: Flipper NFC device"))
        assertTrue(flipperText.contains("UID: A1 B2 C3 D4"))
        val fromFlipper = CrossHardwareFormatCodec.importMifareFromFlipperNfc(flipperText)
        assertEquals(0, DumpAndKeyCodec.compareDumps(origDump, fromFlipper).size)

        // Proxmark3 / ChameleonUltra .json 双向无损转换
        val pm3Json = CrossHardwareFormatCodec.exportMifareToPm3ChameleonJson(origDump)
        assertTrue(pm3Json.contains("\"FileType\": \"mfcard\""))
        val fromPm3 = CrossHardwareFormatCodec.importMifareFromPm3ChameleonJson(pm3Json)
        assertEquals(0, DumpAndKeyCodec.compareDumps(origDump, fromPm3).size)

        // NTAG215 导出 Flipper Zero .nfc
        val simNtag = SimulatedNtag215TagHandle()
        val pages = UltralightNtagEngine().readAllPagesHex(simNtag).getOrThrow()
        val ntagFlipper = CrossHardwareFormatCodec.exportNtagPagesToFlipperNfc("04AABBCCDDEE80", "NTAG215", pages)
        assertTrue(ntagFlipper.contains("Pages total: 135"))
    }

    @Test
    fun `09 test expanded 36 App Scheme rules Music Vinyl and custom rule hot-upsert`() {
        val assetFile = java.io.File("app/src/main/assets/scheme_rules.json")
            .takeIf { it.exists() }
            ?: java.io.File("/home/user/NFCToolbox/app/src/main/assets/scheme_rules.json")
        assertTrue("scheme_rules.json 必须存在", assetFile.exists())

        val engine = AppSchemeAndMusicEngine()
        val count = engine.loadRulesFromJson(assetFile.readText()).getOrThrow()
        assertTrue("扩展规则数量应 >= 36，实际=$count", count >= 36)

        for (rule in engine.getAllRules()) {
            val parsed = engine.parseShareLinkToScheme(rule.sampleInput)
            assertNotNull("Asset 规则未命中: ${rule.ruleId}", parsed)
            assertEquals("规则转换不符: ${rule.ruleId}", rule.expectedScheme, parsed!!.generatedSchemeUri)
        }

        // 测试网易云歌单黑胶唱片模式与自定义规则动态添加
        val playlistVinyl = engine.buildMusicVinylRecords(
            "我在网易云创建的歌单 https://music.163.com/playlist?id=99887766",
            VinylWriteStyle.SCHEME_PLUS_AAR
        ).getOrThrow()
        assertEquals("orpheus://playlist/99887766", (playlistVinyl.single() as NdefRecordModel.AppLaunch).customSchemeUri)

        engine.upsertCustomRule(
            SchemeRule(
                ruleId = "custom_feishu_doc",
                platformName = "飞书文档",
                category = "效率办公",
                packageName = "com.ss.android.lark",
                regexPattern = "feishu\\.cn/docx/([A-Za-z0-9]+)",
                schemeTemplate = "lark://client/docs/{1}",
                sampleInput = "https://example.feishu.cn/docx/AbCdEf123",
                expectedScheme = "lark://client/docs/AbCdEf123"
            )
        )
        val feishu = engine.parseShareLinkToScheme("请审阅飞书文档 https://my.feishu.cn/docx/XyZ987")
        assertEquals("lark://client/docs/XyZ987", feishu?.generatedSchemeUri)
    }

    @Test
    fun `10 test China Lifestyle presets Parking Move Card Huawei OneHop SmartHome and TimeWindow Workflow`() {
        // 16 个国内高频生活预设全校验（含碰一下取快递与支付宝账号名片）
        assertTrue(ChinaLifestyleAndSmartHomeEngine.BUILTIN_CHINA_PRESETS.size >= 14)
        for (preset in ChinaLifestyleAndSmartHomeEngine.BUILTIN_CHINA_PRESETS) {
            val recs = ChinaLifestyleAndSmartHomeEngine.buildPresetRecords(preset)
            assertTrue(NdefCodec.encodeModelsToNdefBytes(recs).isNotEmpty())
        }

        // NFC 临时停车挪车贴 + 矢量二维码生成
        val (parkingRecs, parkingQrSvg) = ChinaLifestyleAndSmartHomeEngine.buildParkingMoveCard(
            ParkingMoveCardConfig("沪A·88888", "13800138000")
        )
        assertEquals(2, parkingRecs.size)
        assertTrue(parkingQrSvg.startsWith("<svg") && parkingQrSvg.contains("</svg>"))

        // 华为鸿蒙 OneHop 碰一碰记录与小米碰一碰记录编码校验
        val huaweiRecs = ChinaLifestyleAndSmartHomeEngine.buildHuaweiOneHopRecords("AA:BB:CC:DD:EE:FF", "11:22:33:44:55:66")
        assertEquals(2, huaweiRecs.size)
        assertTrue(NdefCodec.encodeModelsToNdefBytes(huaweiRecs).isNotEmpty())

        val xiaomiRecs = XiaomiTapConnectEngine.buildXiaomiTapRecords(
            XiaomiTapConfig("小米 SU7 车载中控", XiaomiDeviceType.CAR, "A4:50:46:11:22:33")
        )
        assertEquals(3, xiaomiRecs.size)

        // 一维条码 Code128 SVG
        val code128Svg = QrBarcodeGenerator.generateCode128Svg("NFC-2026-888")
        assertTrue(code128Svg.startsWith("<svg"))

        // 条件自动化工作流跨零点与日间时间窗口纯函数测试
        val orchestrator = TaskOrchestrator()
        assertTrue(orchestrator.isTimeInWindow(LocalTime.of(9, 30), 8, 0, 18, 0))
        assertFalse(orchestrator.isTimeInWindow(LocalTime.of(21, 0), 8, 0, 18, 0))
        // 跨午夜 22:00 ~ 次日 06:30
        assertTrue(orchestrator.isTimeInWindow(LocalTime.of(23, 15), 22, 0, 6, 30))
        assertTrue(orchestrator.isTimeInWindow(LocalTime.of(2, 0), 22, 0, 6, 30))
        assertFalse(orchestrator.isTimeInWindow(LocalTime.of(12, 0), 22, 0, 6, 30))
    }

    @Test
    fun `11 test Offline AES-256-GCM nfcbak Encrypted Backup round-trip wrong password and tamper rejection`() {
        val snapshot = FullVaultSnapshot(
            aliases = listOf(CardAliasEntity("A1B2C3D4", "公司门禁卡")),
            keys = listOf(KeyDictionaryEntity(keyHex = "A0A1A2A3A4A5", groupName = "MAD 公钥")),
            emulationSlots = listOf(EmulationCardSlotEntity(slotName = "家里大门", uidHex = "11223344", isActive = true))
        )

        val encryptedBytes = EncryptedBackupCodec.encryptVaultToBytes(snapshot, "MyStrongPass#2026")
        assertEquals("NFCBAK01", String(encryptedBytes.copyOfRange(0, 8), Charsets.US_ASCII))

        // 正确口令无损解密还原
        val restored = EncryptedBackupCodec.decryptVaultFromBytes(encryptedBytes, "MyStrongPass#2026")
        assertEquals("公司门禁卡", restored.aliases.single().aliasName)
        assertEquals("A0A1A2A3A4A5", restored.keys.single().keyHex)
        assertEquals("家里大门", restored.emulationSlots.single().slotName)

        // 错误口令必须被 GCM AuthTag 拦截失败
        assertThrows(IllegalStateException::class.java) {
            EncryptedBackupCodec.decryptVaultFromBytes(encryptedBytes, "WrongPassword")
        }

        // 密文任意篡改 1 bit 必须被 AES-GCM 完整性校验拦截
        val tampered = encryptedBytes.copyOf()
        tampered[tampered.lastIndex - 3] = (tampered[tampered.lastIndex - 3].toInt() xor 0x01).toByte()
        assertThrows(IllegalStateException::class.java) {
            EncryptedBackupCodec.decryptVaultFromBytes(tampered, "MyStrongPass#2026")
        }

        // Root NCI 配置补丁测试
        val patchedConf = NfcConfigPatcher.patchNfcConfigWithCustomUid("NXP_DEFAULT_SE=0x00", "A1:B2:C3:D4", 0x08)
        assertTrue(patchedConf.contains("0x33, 0x04, 0xA1, 0xB2, 0xC3, 0xD4"))
        assertTrue(patchedConf.contains("0x32, 0x01, 0x08"))
    }

    @Test
    fun `12 test AccessCardNumberCodec bidirectional Wiegand 26 34 8D and 10D reverse lookup`() {
        val breakdown = AccessCardNumberCodec.inspectUidAllFormats("12345678".hexToByteArray())!!
        assertEquals("0305419896", breakdown.forward10D)
        assertEquals("2018915346", breakdown.reverse10D)
        assertEquals("052,22136", breakdown.wiegand26Forward) // 0x34=52, 0x5678=22136

        // 根据卡面 10 位反序码 "2018915346" 反推回 "12345678"
        val candidates10D = AccessCardNumberCodec.reverseSurfaceNumberToCandidateUids("2018915346")
        assertEquals("12345678", candidates10D.first().uid4Hex)

        // 根据韦根 26 "052,22136" 反推
        val candidatesWg26 = AccessCardNumberCodec.reverseSurfaceNumberToCandidateUids("052,22136")
        assertTrue(candidatesWg26.any { it.uid4Hex == "00345678" })
    }

    @Test
    fun `13 test BER-TLV parser and EMV PBOC PPSE Bank Card inspector with PAN privacy masking`() {
        // 嵌套多字节 BER-TLV 解析测试: 6F [ 84="32504159", A5 [ BF0C [ 61 [ 4F=A000000333010101, 50="UnionPay" ] ] ] ]
        val sampleFciHex = "6F24840432504159A51CBF0C1961174F08A000000333010101500B556E696F6E5061795F434E"
        val nodes = BerTlvParser.parse(sampleFciHex.hexToByteArray())
        assertEquals("A000000333010101", BerTlvParser.findFirst(nodes, "4F")?.valueHex)
        assertEquals("UnionPay_CN", BerTlvParser.findFirst(nodes, "50")?.valueAscii)

        // 验证零金额安全 GPO PDOL 动态构造 (9F66 len=4, 9F02 len=6, 5F2A len=2)
        val pdol = "9F66049F02065F2A02".hexToByteArray()
        val gpoCmd = EmvBankCardInspector.buildSafeReadOnlyGpoCommand(pdol).toHexString()
        assertTrue(gpoCmd.startsWith("80A800000E830C360000000000000000000156"))

        // 验证 PAN 强制脱敏
        assertEquals("6228 *********** 8901", EmvBankCardInspector.maskPanForPrivacy("6228480012345678901"))
    }

    @Test
    fun `14 test RFC4493 AES-128-CMAC NIST vectors NTAG424 DNA SUN verify and Ultralight C 3DES auth`() {
        // 1. NIST SP 800-38B / RFC 4493 标准官方测试向量全量校验
        val nistKey = "2B7E151628AED2A6ABF7158809CF4F3C".hexToByteArray()
        assertEquals(
            "BB1D6929E95937287FA37D129B756746",
            Ntag424SdmAndUltralightCCrypto.computeAes128Cmac(nistKey, ByteArray(0)).toHexString()
        )
        val msg16 = "6BC1BEE22E409F96E93D7E117393172A".hexToByteArray()
        assertEquals(
            "070A16B46B4D4144F79BDD9DD04A287C",
            Ntag424SdmAndUltralightCCrypto.computeAes128Cmac(nistKey, msg16).toHexString()
        )
        val msg40 = ("6BC1BEE22E409F96E93D7E117393172AAE2D8A571E03AC9C9EB76FAC45AF8E5130C81C46A35CE411").hexToByteArray()
        assertEquals(
            "DFA66747DE9AE63030CA32611497C827",
            Ntag424SdmAndUltralightCCrypto.computeAes128Cmac(nistKey, msg40).toHexString()
        )

        // 2. NTAG 424 DNA SUN 动态加密防伪参数生成与验签闭环
        val uid7 = "04112233445580".hexToByteArray()
        val sdmKeyHex = "00112233445566778899AABBCCDDEEFF"
        val (piccHex, cmacHex) = Ntag424SdmAndUltralightCCrypto.generateNtag424SunParameters(
            uid7Bytes = uid7,
            readCounter24Bit = 128,
            sdmMetaReadKey16 = sdmKeyHex.hexToByteArray()
        )
        val verified = Ntag424SdmAndUltralightCCrypto.verifyNtag424SunParameters(piccHex, cmacHex, sdmKeyHex).getOrThrow()
        assertTrue(verified.cmacValid)
        assertEquals("04112233445580", verified.uid7Hex)
        assertEquals(128, verified.readCounter)

        val forged = Ntag424SdmAndUltralightCCrypto.verifyNtag424SunParameters(piccHex, "0000000000000000", sdmKeyHex).getOrThrow()
        assertFalse(forged.cmacValid)

        // 3. MIFARE Ultralight C 2-Key 3DES 双向挑战应答认证测试
        val ulcKey16 = "49454D4B41455242214E4143554F5946".hexToByteArray()
        val key24 = ulcKey16 + ulcKey16.copyOfRange(0, 8)
        val cardRndB = "0102030405060708".hexToByteArray()
        var savedEncRndB = ByteArray(8)

        val simUltralightC = object : TagHandle {
            override val uid = "04AABBCC112280".hexToByteArray()
            override val techNames = listOf("NfcA", "MifareUltralight")
            override val hardwareSupportsMifareClassic = true
            override fun nfcA(): NfcAPort = object : NfcAPort {
                private var connected = false
                override val atqa = byteArrayOf(0x44, 0x00)
                override val sak: Short = 0x00
                override var timeoutMs = 500
                override val isConnected get() = connected
                override fun connect() { connected = true }
                override fun close() { connected = false }
                override fun transceive(data: ByteArray): ByteArray {
                    val cmd = data[0].toInt() and 0xFF
                    if (cmd == 0x1A) {
                        val enc = javax.crypto.Cipher.getInstance("DESede/CBC/NoPadding").apply {
                            init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key24, "DESede"), javax.crypto.spec.IvParameterSpec(ByteArray(8)))
                        }
                        savedEncRndB = enc.doFinal(cardRndB)
                        return byteArrayOf(0xAF.toByte()) + savedEncRndB
                    } else if (cmd == 0xAF) {
                        val dec = javax.crypto.Cipher.getInstance("DESede/CBC/NoPadding").apply {
                            init(javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key24, "DESede"), javax.crypto.spec.IvParameterSpec(savedEncRndB))
                        }
                        val plainAB = dec.doFinal(data.copyOfRange(1, 17))
                        val rndA = plainAB.copyOfRange(0, 8)
                        val rndBRot = plainAB.copyOfRange(8, 16)
                        check(rndBRot.contentEquals(Ntag424SdmAndUltralightCCrypto.rotateLeft1Byte(cardRndB)))
                        val encResp = javax.crypto.Cipher.getInstance("DESede/CBC/NoPadding").apply {
                            init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key24, "DESede"), javax.crypto.spec.IvParameterSpec(data.copyOfRange(9, 17)))
                        }
                        return byteArrayOf(0x00) + encResp.doFinal(Ntag424SdmAndUltralightCCrypto.rotateLeft1Byte(rndA))
                    }
                    error("未知指令")
                }
            }
            override fun nfcB(): NfcBPort? = null
            override fun nfcF(): NfcFPort? = null
            override fun nfcV(): NfcVPort? = null
            override fun isoDep(): IsoDepPort? = null
            override fun mifareClassic(): MifareClassicPort? = null
            override fun mifareUltralight(): UltralightPort? = null
            override fun ndef(): NdefPort? = null
            override fun ndefFormatable(): NdefFormatablePort? = null
        }
        assertTrue(Ntag424SdmAndUltralightCCrypto.authenticateUltralightC3Des(simUltralightC, ulcKey16).isSuccess)
    }

    @Test
    fun `15 test NTAG215 540B raw bin Amiibo inspect safe write CapacityEstimator and Encrypted Secret Capsule`() {
        val simNtag = SimulatedNtag215TagHandle()
        val bin540 = NtagRawBinEngine.exportTagToRawBin(simNtag).getOrThrow()
        assertEquals(540, bin540.size)

        // 构造公开玩偶结构标识 (CC=F110FFEE + Page 21..22 Model Hex)
        "F110FFEE".hexToByteArray().copyInto(bin540, 12)
        "0100000000020002".hexToByteArray().copyInto(bin540, 0x54)
        val info = NtagRawBinEngine.inspectRawBin(bin540).getOrThrow()
        assertTrue(info.isAmiiboStructure)
        assertEquals("01000000", info.amiiboHeadHex)
        assertEquals("00020002", info.amiiboTailHex)

        val blankTarget = SimulatedNtag215TagHandle("04998877665580".hexToByteArray())
        val writeRes = NtagRawBinEngine.writeRawBinSafelyToNtag(blankTarget, bin540, writeCcPage3 = false, applyLockBytesLast = false)
        assertTrue(writeRes.isSuccess)

        // 容量预算计算器
        val budget = NdefCapacityEstimator.estimateBudget(
            listOf(NdefRecordModel.WifiNetwork("GuestWiFi", "Pass12345678"), NdefRecordModel.Url("https://example.com"))
        )
        assertTrue(budget.rawNdefBytes > 50)
        assertFalse(budget.chipCompatibility.first { it.usableBytes == 48 }.fits) // Ultralight 48B 装不下
        assertTrue(budget.chipCompatibility.first { it.usableBytes == 504 }.fits) // NTAG215 504B 轻松装下

        // AES-256-GCM 私密加密胶囊 NDEF 记录加解密与防错测试
        val capsule = EncryptedNdefNoteCodec.buildEncryptedSecretRecord("大门应急密码: 849201#", "Lock#999", "家里智能锁应急")
        val (hint, plain) = EncryptedNdefNoteCodec.decryptSecretRecord(capsule, "Lock#999").getOrThrow()
        assertEquals("家里智能锁应急", hint)
        assertEquals("大门应急密码: 849201#", plain)
        assertTrue(EncryptedNdefNoteCodec.decryptSecretRecord(capsule, "WrongPass").isFailure)
    }

    @Test
    fun `16 test Mifare single block read write anti-brick trailer guard and MAD directory parser`() {
        val userK = "112233445566"
        val simM1 = SimulatedMifare1KTagHandle(initialTrailerKey6 = userK.hexToByteArray())
        val engine = MifareClassicEngine()

        // 单块正常读写
        val payloadHex = "0123456789ABCDEF0123456789ABCDEF"
        assertTrue(engine.writeSingleBlock(simM1, 1, 0, payloadHex, userK).isSuccess)
        assertEquals(payloadHex, engine.readSingleBlock(simM1, 1, 0, userK).getOrThrow())

        // 尾块非法 AccessBits 在普通模式下提示防锁死，在专家无限制模式下不封锁底层写入！
        val badTrailerHex = userK + "00000069" + userK
        assertTrue(engine.writeSingleBlock(simM1, 1, 3, badTrailerHex, userK, allowRawInvalidAccessBits = false).isFailure)
        assertTrue(engine.writeSingleBlock(simM1, 1, 3, badTrailerHex, userK, allowRawInvalidAccessBits = true).isSuccess)

        // MAD1 目录解析与 CRC-8 验证
        val simNdefM1 = SimulatedMifare1KTagHandle(initialTrailerKey6 = userK.hexToByteArray())
        engine.formatMifareClassicForNdef(simNdefM1, currentKeyHex = userK, startSector = 1, endSectorInclusive = 5).getOrThrow()
        val dump = engine.readFullDump(simNdefM1, listOf(userK)).getOrThrow()
        val (madCrcOk, madEntries) = engine.parseMadDirectory(dump)
        assertTrue(madCrcOk)
        assertEquals(5, madEntries.size)
        assertTrue(madEntries.all { it.second.contains("E103") })
    }

    @Test
    fun `17 test Single-Session APDU Script Runner 61XX GET RESPONSE 6CXX Le fix and RF Benchmark`() {
        var cardAppSelected = false
        val statefulCpuCard = object : TagHandle {
            override val uid = "08AABBCC".hexToByteArray()
            override val techNames = listOf("NfcA", "IsoDep")
            override val hardwareSupportsMifareClassic = true
            override fun isoDep(): IsoDepPort = object : IsoDepPort {
                private var connected = false
                override val historicalBytes: ByteArray? = null
                override val hiLayerResponse: ByteArray? = null
                override var timeoutMs = 1000
                override val isConnected get() = connected
                override fun connect() { connected = true }
                override fun close() { connected = false; cardAppSelected = false } // 关闭连接即丢失选择态！
                override fun transceive(commandApdu: ByteArray): ByteArray {
                    val hex = commandApdu.toHexString()
                    return when {
                        hex == "00A404000411223344" -> { cardAppSelected = true; "9000".hexToByteArray() }
                        hex == "00B0000000" -> if (!cardAppSelected) "6986".hexToByteArray() else "6C04".hexToByteArray()
                        hex == "00B0000004" -> "DEADBEEF6102".hexToByteArray()
                        hex == "00C0000002" -> "CAFE9000".hexToByteArray()
                        else -> "9000".hexToByteArray()
                    }
                }
            }
            override fun nfcA(): NfcAPort? = null
            override fun nfcB(): NfcBPort? = null
            override fun nfcF(): NfcFPort? = null
            override fun nfcV(): NfcVPort? = null
            override fun mifareClassic(): MifareClassicPort? = null
            override fun mifareUltralight(): UltralightPort? = null
            override fun ndef(): NdefPort? = null
            override fun ndefFormatable(): NdefFormatablePort? = null
        }

        val rawIo = RawIoApduEngine()
        val entries = rawIo.executeApduScriptInSingleSession(
            statefulCpuCard,
            listOf("00A404000411223344 # 选择应用", "00B0000000 # 自动触发 6C04 修正并拼接 6102")
        ).getOrThrow()
        assertEquals(2, entries.size)
        assertEquals("DE AD BE EF CA FE 90 00", entries[1].rxHex)

        val bench = rawIo.benchmarkTagRfStability(SimulatedNtag215TagHandle(), rounds = 10)
        assertEquals(100, bench.successRatePercent)
    }

    @Test
    fun `18 test Dual-Mode HCE Type4 P2 compatibility and Virtual Blank Tag 00D6 write capture`() {
        val hce = cn.nfctoolbox.root.Type4NdefHceStateMachine()
        CardEmulationHceService.allowExternalWrite = true

        // 1. SELECT Type 4 AID -> SELECT CC (P2=00 兼容模式!) -> READ CC
        assertEquals("9000", hce.handleApdu("00A4040007D276000085010100".hexToByteArray()).toHexString())
        assertEquals("9000", hce.handleApdu("00A4000002E103".hexToByteArray()).toHexString())
        val ccResp = hce.handleApdu("00B000000F".hexToByteArray()).toHexString()
        assertTrue(ccResp.endsWith("009000")) // WriteAccess=00 (允许外部写入)

        // 2. SELECT NDEF File (P2=0C) -> 分步执行标准 Type 4 UPDATE BINARY (00 D6) 写入新 NDEF 消息
        assertEquals("9000", hce.handleApdu("00A4000C02E104".hexToByteArray()).toHexString())
        assertEquals("9000", hce.handleApdu("00D60000020000".hexToByteArray()).toHexString()) // 清零 NLEN
        val testMsg = NdefCodec.encodeModelsToNdefBytes(listOf(NdefRecordModel.PlainText("隔空虚拟靶卡抓包成功")))
        val writeBodyCmd = byteArrayOf(0x00, 0xD6.toByte(), 0x00, 0x02, testMsg.size.toByte()) + testMsg
        assertEquals("9000", hce.handleApdu(writeBodyCmd).toHexString())
        val nlenCmd = byteArrayOf(0x00, 0xD6.toByte(), 0x00, 0x00, 0x02, ((testMsg.size ushr 8) and 0xFF).toByte(), (testMsg.size and 0xFF).toByte())
        assertEquals("9000", hce.handleApdu(nlenCmd).toHexString())

        // 3. 验证虚拟靶卡流已实时捕获并解码外部写入的文本记录！
        val captured = CardEmulationHceService.receivedVirtualWrites.value
        assertEquals("隔空虚拟靶卡抓包成功", (captured.single() as NdefRecordModel.PlainText).text)
        CardEmulationHceService.allowExternalWrite = false
    }

    @Test
    fun `19 test Deep Transit Card inspection city code issuer operator gate logs and write guard`() {
        val simTransit = SimulatedTUnionTransitTagHandle(balanceCents = 6850)
        val inspector = TagInspector()
        val report = inspector.inspect(simTransit, emptyList())
        val transit = report.transitCardInfo!!

        assertEquals("¥68.50", transit.balanceYuanFormatted)
        assertEquals("2000", transit.cityCodeHex)
        assertTrue(transit.cityNameZh.contains("上海"))
        assertTrue(transit.issuerNameZh.contains("交通运输部"))
        assertTrue(transit.operatorNameZh.contains("上海"))
        assertEquals("2024-01-01", transit.issueDate)
        assertEquals("2034-01-01", transit.expiryDate)
        assertEquals("A000000632010105", transit.aidHex)
        assertTrue(transit.gateRecords.isNotEmpty())
        assertTrue(transit.gateRecords.first().gateStatusZh.contains("进站"))
        assertTrue(transit.highRiskWarningZh.contains("后果自负"))

        // 验证防误写高危守卫：尝试向交通卡执行 NDEF 写入必须被立即拦截！
        val ndefOps = NdefOperationsEngine()
        val writeAttempt = ndefOps.writeRecordsWithVerification(
            simTransit,
            listOf(NdefRecordModel.PlainText("禁止覆盖交通卡"))
        )
        assertTrue(writeAttempt.isFailure)
        assertTrue(writeAttempt.exceptionOrNull()!!.message!!.contains("已底层拦截一切写卡修改操作"))
    }

    @Test
    fun `20 test Sony FeliCa NfcF Suica Octopus IDm PMm and 0x090F gate history parser`() {
        val fakeFelica = object : TagHandle {
            override val uid: ByteArray = "0114011234567890".hexToByteArray()
            override val techNames: List<String> = listOf("android.nfc.tech.NfcF")
            override val hardwareSupportsMifareClassic: Boolean = false
            override fun isoDep(): IsoDepPort? = null
            override fun nfcA(): NfcAPort? = null
            override fun nfcB(): NfcBPort? = null
            override fun nfcV(): NfcVPort? = null
            override fun mifareClassic(): MifareClassicPort? = null
            override fun mifareUltralight(): UltralightPort? = null
            override fun ndef(): NdefPort? = null
            override fun ndefFormatable(): NdefFormatablePort? = null
            override fun nfcF(): NfcFPort = object : NfcFPort {
                private var connected = false
                override val isConnected: Boolean get() = connected
                override var timeoutMs: Int = 1000
                override val manufacturer: ByteArray = "03014B024F4993FF".hexToByteArray() // PMm
                override val systemCode: ByteArray = "0003".hexToByteArray() // JR East Suica / ICOCA
                override fun connect() { connected = true }
                override fun close() { connected = false }
                override fun transceive(data: ByteArray): ByteArray {
                    if (data.size >= 2 && data[1].toInt() == 0x00) {
                        // Polling response: [Len][0x01][IDm 8B][PMm 8B][SysCode 2B]
                        val pBody = byteArrayOf(0x01) + uid + manufacturer + systemCode
                        return byteArrayOf((pBody.size + 1).toByte()) + pBody
                    }
                    // Read Without Encryption response: [Len][0x07][IDm 8B][SF1=00][SF2=00][Count=01][Block 16B]
                    val block = ByteArray(16)
                    block[1] = 0x16 // 闸机出站扣费
                    // Date packed: 2026-05-18 -> ((26 shl 9) or (5 shl 5) or 18) = 0x34B2
                    block[4] = 0x34; block[5] = 0xB2.toByte()
                    block[6] = 0x01; block[7] = 0x02 // Entry station
                    block[8] = 0x03; block[9] = 0x08 // Exit station
                    // Balance LE = 1580 JPY (0x062C -> 2C 06)
                    block[10] = 0x2C; block[11] = 0x06
                    val body = byteArrayOf(0x07) + uid + byteArrayOf(0x00, 0x00, 0x01) + block
                    return byteArrayOf((body.size + 1).toByte()) + body
                }
            }
        }
        val info = TransitAndFinanceCardReader.readTransitOrFinanceCard(null, fakeFelica.nfcF(), fakeFelica.uid)!!
        assertEquals("0114011234567890", info.idmHex)
        assertEquals("03014B024F4993FF", info.pmmHex)
        assertEquals("¥1580 (JPY)", info.balanceYuanFormatted)
        assertEquals("2026-05-18", info.gateRecords.single().timestampFormatted)
    }

    @Test
    fun `21 test PixelCardEmulator style Android 15 No-Root RawNciProtocolCodec round-trip`() {
        val params = listOf(
            RawNciProtocolCodec.PARAM_NFCC_CONFIG_CONTROL to byteArrayOf(0x00),
            RawNciProtocolCodec.PARAM_LA_SEL_INFO to byteArrayOf(0x08),
            RawNciProtocolCodec.PARAM_LA_NFCID1 to "A1B2C3D4".hexToByteArray()
        )
        val setPayload = RawNciProtocolCodec.encodeCoreSetConfigPayload(params)
        // [Count=3][85 01 00][32 01 08][33 04 A1 B2 C3 D4]
        assertEquals("038501003201083304A1B2C3D4", setPayload.toHexString())

        // 构造模拟 CORE_GET_CONFIG 控制器响应: [Status=0x00] + setPayload
        val getResp = byteArrayOf(0x00) + setPayload
        val decoded = RawNciProtocolCodec.decodeCoreGetConfigResponse(getResp).getOrThrow()
        assertEquals(3, decoded.size)
        assertEquals("A1B2C3D4", decoded[RawNciProtocolCodec.PARAM_LA_NFCID1]!!.toHexString())
        assertEquals("08", decoded[RawNciProtocolCodec.PARAM_LA_SEL_INFO]!!.toHexString())
    }

    @Test
    fun `22 test Alipay Blue Ring QR pixel offline decode exact token splicing NFC ring supplement and strict 2-step order`() {
        // 1. 使用用户给出的真实示例链接生成二维码像素矩阵（白码黑底反色海报）并离线识别
        val userQrExample = "https://qr.alipay.com/fkx14683e6wzxxymurum0eb?t=1796448538698"
        val bitMatrix = QRCodeWriter().encode(userQrExample, BarcodeFormat.QR_CODE, 200, 200)
        val invertedPosterPixels = IntArray(200 * 200) { idx ->
            val x = idx % 200
            val y = idx / 200
            if (bitMatrix.get(x, y)) -0x1 else -0x1000000
        }
        val decodedQr = AlipayTouchAndRingEngine.decodeQrFromArgbPixels(200, 200, invertedPosterPixels).getOrThrow()
        assertEquals(userQrExample, decodedQr)

        // 2. 验证精准提取 xx 部分（fkx14683e6wzxxymurum0eb）+ 无蓝环默认模板一字不差拼接！
        val defaultBuild = AlipayTouchAndRingEngine.buildAlipayRingFromInput(decodedQr).getOrThrow()
        assertEquals("fkx14683e6wzxxymurum0eb", defaultBuild.extractedCodeToken)
        assertEquals(
            "https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252Ffkx14683e6wzxxymurum0eb",
            defaultBuild.generatedOuterUrlOrScheme
        )
        assertEquals("com.eg.android.AlipayGphone", defaultBuild.targetAppPackage)
        assertEquals(2, defaultBuild.records.size)

        // 3. 验证「两个步骤绝对不能反」：若故意颠倒 [AAR, URL] 顺序必须立即拦截报错！
        val reversedRecords = listOf(defaultBuild.records[1], defaultBuild.records[0])
        assertTrue(runCatching { AlipayTouchAndRingEngine.verifyStrictAlipayRecordOrderOrThrow(reversedRecords) }.isFailure)

        // 4. 验证有实体蓝环的商家：直接 NFC 读取实体蓝环提取商家参数（如 %253FnoT%253D...）并替换为新码值补充！
        val merchantPhysicalRingRecords = AlipayTouchAndRingEngine.buildStrictOrderedAlipayRecords(
            "https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252FfkxOLD999999%253FnoT%253Dmerchant_ring_abc"
        )
        val extractedTpl = AlipayTouchAndRingEngine.extractTemplateFromPhysicalBlueRing(merchantPhysicalRingRecords).getOrThrow()
        assertEquals("fkxOLD999999", extractedTpl.existingCodeTokenFromNfc)
        assertEquals("%253FnoT%253Dmerchant_ring_abc", extractedTpl.blueRingMerchantParam)

        val merchantReplacedBuild = AlipayTouchAndRingEngine.buildAlipayRingFromInput(
            rawQrUrlOrCode = userQrExample,
            templateConfig = extractedTpl
        ).getOrThrow()
        assertEquals(
            "https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252Ffkx14683e6wzxxymurum0eb%253FnoT%253Dmerchant_ring_abc",
            merchantReplacedBuild.generatedOuterUrlOrScheme
        )

        // 5. 验证 NFC 读取一张只有裸收款码的半成品旧卡，自动补充完整默认蓝环前缀 + 第2步支付宝启动包名！
        val incompleteOldTagRecords = listOf(NdefRecordModel.Url("https://qr.alipay.com/fkx14683e6wzxxymurum0eb"))
        val supplementTpl = AlipayTouchAndRingEngine.extractTemplateFromPhysicalBlueRing(incompleteOldTagRecords).getOrThrow()
        val supplementedBuild = AlipayTouchAndRingEngine.buildAlipayRingFromInput("", templateConfig = supplementTpl).getOrThrow()
        assertEquals(defaultBuild.generatedOuterUrlOrScheme, supplementedBuild.generatedOuterUrlOrScheme)
        assertEquals(2, supplementedBuild.records.size)

        // 6. 写入 NTAG215 与 M1 1K 并从卡片底层回读校验：第 1 条一定是 URL，第 2 条一定是 com.eg.android.AlipayGphone！
        val ntag = SimulatedNtag215TagHandle()
        val writeNtagMsg = AlipayTouchAndRingEngine.writeAlipayTouchTagSafely(
            targetTag = ntag,
            buildResult = defaultBuild,
            lockPolicy = AlipayTagLockPolicy.PASSWORD_WRITE_LOCK
        ).getOrThrow()
        assertTrue(writeNtagMsg.contains("防篡改写保护密码锁"))
        val readBackModels = TagInspector().inspect(ntag, emptyList()).ndefRecords
        val reverseInfo = AlipayTouchAndRingEngine.inspectExistingAlipayRing(readBackModels)!!
        assertTrue(reverseInfo.isStrictOrderValid)
        assertEquals("fkx14683e6wzxxymurum0eb", reverseInfo.extractedCodeToken)

        val bandKey = "ABCDEF123456"
        // 模拟真机未格式化空白 M1 卡（无系统 NdefPort / NdefFormatablePort，仅暴露底层 MifareClassicPort 扇区读写）
        val rawM1Backing = SimulatedMifare1KTagHandle(initialTrailerKey6 = bandKey.hexToByteArray())
        val realDeviceBlankM1 = object : TagHandle by rawM1Backing {
            override fun ndef(): cn.nfctoolbox.nfc.NdefPort? = null
            override fun ndefFormatable(): cn.nfctoolbox.nfc.NdefFormatablePort? = null
        }
        val writeBandMsg = AlipayTouchAndRingEngine.writeAlipayTouchTagSafely(
            targetTag = realDeviceBlankM1,
            buildResult = defaultBuild,
            lockPolicy = AlipayTagLockPolicy.LEAVE_UNLOCKED,
            userConfiguredM1KeyHex = bandKey
        ).getOrThrow()
        assertTrue(writeBandMsg.contains("成功"))
        // 验证通过底层 M1 扇区直接回读出的两条记录与顺序 100% 一致！
        val m1ReadBack = TagInspector().inspect(realDeviceBlankM1, listOf(bandKey)).ndefRecords
        assertEquals(2, m1ReadBack.size)
        assertTrue(AlipayTouchAndRingEngine.inspectExistingAlipayRing(m1ReadBack)!!.isStrictOrderValid)

        // 7. 验证真机原厂 NTAG215 实体小蓝环头部含 `01 03 A0 0C 34` (Lock Control TLV, 其第2字节恰好是 0x03!) 时绝不误判截断！
        val factoryNtagWithLockTlv = SimulatedNtag215TagHandle()
        val rawAlipayNdef = NdefCodec.encodeModelsToNdefBytes(defaultBuild.records)
        val lockTlvPlusNdef = byteArrayOf(0x01, 0x03, 0xA0.toByte(), 0x0C, 0x34, 0x03, rawAlipayNdef.size.toByte()) +
            rawAlipayNdef + byteArrayOf(0xFE.toByte())
        val paddedPages = lockTlvPlusNdef.copyOf(((lockTlvPlusNdef.size + 3) / 4) * 4)
        factoryNtagWithLockTlv.mifareUltralight().apply {
            connect()
            for (p in 0 until paddedPages.size / 4) {
                writePage(4 + p, paddedPages.copyOfRange(p * 4, p * 4 + 4))
            }
            close()
        }
        val parsedFromTlvPages = UltralightNtagEngine().readNdefTlvFromPages(factoryNtagWithLockTlv).getOrThrow()!!
        assertTrue(parsedFromTlvPages.contentEquals(rawAlipayNdef))
    }

    @Test
    fun `23 test SelfTapLoopbackEngine virtual tag pipeline for Honor of Kings and Alipay Ring`() {
        val hokRecords = listOf(NdefRecordModel.AppLaunch("com.tencent.tmgp.sgame", null, true))
        val virtualTag = SelfTapLoopbackEngine.buildLoopbackVirtualTag(hokRecords)
        val inspected = TagInspector().inspect(virtualTag, emptyList())
        assertEquals(1, inspected.ndefRecords.size)
        assertEquals("com.tencent.tmgp.sgame", (inspected.ndefRecords.single() as NdefRecordModel.AppLaunch).packageName)
        assertEquals("GAME_AND_APP", CardProductClassifier.classifyInspectedReport(inspected))
    }

    @Test
    fun `24 test DeviceNfcChipDetector vendor and Crypto1 inference`() {
        val nxp = DeviceNfcChipDetector.inferChipVendorAndModel(null, null, "nq-nci", "Xiaomi", "24129PN74C")
        assertTrue(nxp.first.contains("NXP"))

        val stPixel = DeviceNfcChipDetector.inferChipVendorAndModel(null, null, "", "Google", "Pixel 9 Pro")
        assertTrue(stPixel.first.contains("STMicroelectronics"))
    }

    @Test
    fun `25 test DeviceLoadAndConcurrencyGovernor parallel external key import and multi-sector assessment`() = runBlocking {
        val gov = DeviceLoadAndConcurrencyGovernor()
        gov.updateTuningConfig(workerThreads = 4, rfAttemptCooldownMs = 1L, autoThrottleOnHighLoad = true)
        val snap = gov.sampleDeviceLoad(null)
        assertTrue(snap.cpuCores >= 1)

        // 模拟用户导入 1,200 行含注释与重复项的外部测试密钥文本，验证多线程去重准确性
        val rawExternalKeys = (1..1200).joinToString("\n") { i ->
            "%012X # user key %d".format(i % 300, i)
        }
        val parsed = gov.parseUserKeyStreamParallel(rawExternalKeys, null)
        assertEquals(300, parsed.size)

        // 验证多扇区模拟能力评估器：纯空扇区 M1 vs 含加密非零业务数据扇区 M1
        val userK = "123456123456"
        val blankM1 = SimulatedMifare1KTagHandle(initialTrailerKey6 = userK.hexToByteArray())
        val blankRep = TagInspector().inspect(blankM1, listOf(userK))
        val blankDump = MifareClassicEngine().readFullDump(blankM1, listOf(userK)).getOrThrow()
        val pureUidAssess = gov.assessMultiSectorEmulation(blankRep, blankDump)
        assertEquals(0, pureUidAssess.encryptedSectorCount)
        assertTrue(pureUidAssess.canPhoneEmulateUidDirectly)
    }

    @Test
    fun `26 test Selective Multi-Sector Read Write and CardProductClassifier 11 categories`() = runBlocking {
        val userK = "AABBCCDDEEFF"
        val srcM1 = SimulatedMifare1KTagHandle("A1B2C3D4".hexToByteArray(), initialTrailerKey6 = userK.hexToByteArray())
        val engine = MifareClassicEngine()
        // 在源卡扇区 2 和扇区 5 各写入不同业务数据
        engine.writeSingleBlock(srcM1, 2, 0, "11111111222222223333333344444444", userK)
        engine.writeSingleBlock(srcM1, 5, 0, "AAAAAAAABBBBBBBBCCCCCCCCDDDDDDDD", userK)

        // 仅按需勾选读取扇区 {0, 5}（跳过扇区 2！）
        val partialDump = engine.readFullDumpSuspend(
            tag = srcM1,
            dictionaryKeysHex = listOf(userK),
            selectedSectors = setOf(0, 5),
            rfAttemptCooldownMs = 0L
        ).getOrThrow()
        assertNull(partialDump.sectors[2].blocks[0]) // 未勾选扇区跳过不读
        assertEquals("AAAAAAAABBBBBBBBCCCCCCCCDDDDDDDD", partialDump.sectors[5].blocks[0])

        // 按需仅将扇区 {5} 写入目标卡，确保目标卡扇区 0 等不被触碰
        val dstM1 = SimulatedMifare1KTagHandle("99887766".hexToByteArray(), initialTrailerKey6 = userK.hexToByteArray())
        val written = engine.writeDumpToTarget(
            targetTag = dstM1,
            sourceDump = partialDump,
            targetKeysHex = listOf(userK),
            selectedSectors = setOf(5)
        ).getOrThrow()
        assertEquals(3, written)
        assertEquals("AAAAAAAABBBBBBBBCCCCCCCCDDDDDDDD", engine.readSingleBlock(dstM1, 5, 0, userK).getOrThrow())

        // 验证卡品智能分类器
        val alipayRecs = AlipayTouchAndRingEngine.buildAlipayRingFromInput("https://qr.alipay.com/fkx1234567890").getOrThrow().records
        assertEquals("ALIPAY_TOUCH", CardProductClassifier.classifyNdefRecords(alipayRecs))
        val vinylRecs = listOf(NdefRecordModel.AppLaunch("com.netease.cloudmusic", "orpheus://song/186016", true))
        assertEquals("MUSIC_VINYL", CardProductClassifier.classifyNdefRecords(vinylRecs))
    }

    @Test
    fun `27 test External 532 PN532 PCR532 and Panda Gen2 Youth UART codec Gen1a backdoor and LF ID`() {
        // 1. 验证标准 PN532 HSU 唤醒帧与校验和: SAMConfiguration (D4 14 01 14 01)
        val samFrame = Pn532FrameCodec.encodeCommandFrame(0x14, byteArrayOf(0x01, 0x14, 0x01), includeWakeup = false)
        assertEquals("0000FF05FBD4140114010200", samFrame.toHexString())

        // 2. 构造内存仿真 PN532 + 熊猫双频串口硬件响应器，完整测试寻卡、M1 扇区读写、Gen1a 7-bit 0x40 后门写卡及 125kHz ID 读卡
        val fakeSerial = object : ExternalByteChannel {
            override var isOpen: Boolean = false
            override val transportType = ExternalTransportType.VIRTUAL_SIMULATED
            private var nextResponse: ByteArray = ByteArray(0)
            private val m1Blocks = Array(64) { ByteArray(16) }

            override fun open() { isOpen = true }
            override fun close() { isOpen = false }
            override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray =
                nextResponse.also { nextResponse = ByteArray(0) }

            override fun write(data: ByteArray, timeoutMs: Int) {
                // 熊猫双频 125kHz ID 扩展帧 (AA BB ...)
                if (data.size >= 5 && data[0] == 0xAA.toByte() && data[1] == 0xBB.toByte()) {
                    nextResponse = ("AABB070001" + "1A2B3C4D5E" + "00").hexToByteArray()
                    return
                }
                // 提取 D4 后的命令字节
                val d4Idx = data.indexOfFirst { it == 0xD4.toByte() }
                val cmd = data[d4Idx + 1].toInt() and 0xFF
                val args = data.copyOfRange(d4Idx + 2, data.size - 2)
                val respPayload = when (cmd) {
                    0x14 -> ByteArray(0) // SAMConfig
                    0x02 -> byteArrayOf(0x32, 0x01, 0x06, 0x07) // PN532 v1.6
                    0x32 -> ByteArray(0) // RFConfig
                    0x08 -> ByteArray(0) // WriteRegister (7-bit Gen1a framing)
                    0x4A -> byteArrayOf(0x01, 0x01, 0x00, 0x04, 0x08, 0x04, 0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())
                    0x42 -> byteArrayOf(0x00, 0x0A) // InCommunicateThru -> Gen1a ACK 0x0A
                    0x40 -> { // InDataExchange
                        val sub = args[1].toInt() and 0xFF
                        val blk = args[2].toInt() and 0xFF
                        when (sub) {
                            0x60, 0x61 -> byteArrayOf(0x00)
                            0x30 -> byteArrayOf(0x00) + m1Blocks[blk]
                            0xA0 -> {
                                m1Blocks[blk] = args.copyOfRange(3, 19)
                                byteArrayOf(0x00)
                            }
                            else -> byteArrayOf(0x00)
                        }
                    }
                    else -> ByteArray(0)
                }
                val bodyLen = 2 + respPayload.size
                val lcs = ((-bodyLen) and 0xFF).toByte()
                var sum = (0xD5) + ((cmd + 1) and 0xFF)
                respPayload.forEach { sum += (it.toInt() and 0xFF) }
                val dcs = ((-sum) and 0xFF).toByte()
                nextResponse = Pn532FrameCodec.ACK_FRAME +
                    byteArrayOf(0x00, 0x00, 0xFF.toByte(), bodyLen.toByte(), lcs, 0xD5.toByte(), (cmd + 1).toByte()) +
                    respPayload + byteArrayOf(dcs, 0x00)
            }
        }

        val pandaDriver = Pn532ExternalDriver(fakeSerial, ExternalReaderModel.PANDA_GEN2)
        val status = pandaDriver.initializeAndReadStatus()
        assertEquals("PN532 v1.6", status.firmwareVersion)

        // 通过 ExternalReaderTagHandle 无缝接入 TagInspector 与 MifareClassicEngine！
        val target = pandaDriver.scanHf14aTag()!!
        assertEquals("DEADBEEF", target.uid.toHexString())
        val tagHandle = ExternalReaderTagHandle(pandaDriver, target)
        MifareClassicEngine().writeSingleBlock(tagHandle, 1, 0, "CAFEBABE00112233445566778899AABB", "FFFFFFFFFFFF").getOrThrow()
        assertEquals("CAFEBABE00112233445566778899AABB", MifareClassicEngine().readSingleBlock(tagHandle, 1, 0, "FFFFFFFFFFFF").getOrThrow())

        // 验证 532/熊猫 硬件级 7-bit 0x40 + 0x43 一代 UID 0 块改写！
        assertTrue(pandaDriver.writeGen1aMagicBlock0(ByteArray(16)))

        // 验证熊猫双频 125kHz ID 门禁卡读取
        val lfRes = pandaDriver.scanLfIdCard()!!
        assertEquals("1A2B3C4D5E", lfRes.idHex)
    }

    @Test
    fun `28 test External 122 ACR122U and 654 CCID PC-SC Pseudo-APDU and Direct PN532 Tunnel`() {
        val blocks = Array(16) { ByteArray(16) }
        val driver654 = Acr122And654CcidDriver(
            model = ExternalReaderModel.READER_654,
            apduTransceiver = { apdu ->
                val hex = apdu.toHexString()
                when {
                    hex == "FF00480000" -> "654_DUAL_READER_V2".toByteArray()
                    hex.startsWith("FF000000") && apdu[6] == 0x4A.toByte() ->
                        ("D54B010100040804" + "88776655" + "9000").hexToByteArray()
                    hex.startsWith("FF82000006") -> "9000".hexToByteArray()
                    hex.startsWith("FF86000005") -> "9000".hexToByteArray()
                    hex.startsWith("FFD600") -> {
                        val blk = apdu[3].toInt() and 0xFF
                        blocks[blk] = apdu.copyOfRange(5, 21)
                        "9000".hexToByteArray()
                    }
                    hex.startsWith("FFB000") -> {
                        val blk = apdu[3].toInt() and 0xFF
                        blocks[blk] + "9000".hexToByteArray()
                    }
                    else -> "9000".hexToByteArray()
                }
            }
        )
        val st = driver654.initializeAndReadStatus()
        assertEquals("654_DUAL_READER_V2", st.firmwareVersion)
        val scanned = driver654.scanHf14aTag()!!
        assertEquals("88776655", scanned.uid.toHexString())

        val handle = ExternalReaderTagHandle(driver654, scanned)
        assertTrue(driver654.mifareAuthenticate(4, "FFFFFFFFFFFF".hexToByteArray(), false, scanned.uid))
        driver654.mifareWriteBlock(4, "0102030405060708090A0B0C0D0E0F10".hexToByteArray())
        assertEquals("0102030405060708090A0B0C0D0E0F10", handle.mifareClassic()!!.let {
            it.connect(); val r = it.readBlock(4).toHexString(); it.close(); r
        })
    }

    @Test
    fun `29 test Chameleon Ultra and Panda 3 Pro Ultra 16-Slot Multi-Sector Emulation and Detection Log`() {
        // 1. 验证 ChameleonUltra 官方帧编码: CMD=1000 (0x03E8), STATUS=0, LEN=0 -> 11 EF 03 E8 00 00 00 00 15 00
        val verCmd = ChameleonUltraCodec.encodeFrame(1000)
        assertEquals("11EF03E8000000001500", verCmd.toHexString())

        // 验证熊猫3代Ultra PM3 NG 双核协议头 ("PM3a")
        val pm3Ping = Proxmark3NgCodec.encodePm3NgCommand(0x0109, byteArrayOf(0x01, 0x02))
        assertEquals("504D3361", pm3Ping.copyOfRange(0, 4).toHexString())

        // 2. 模拟一台 16IC+16ID 卡槽的「熊猫🐼3代Ultra」蓝牙外设：测试多扇区加密 Dump 上传至卡槽 #12 及拉取 18 字节门禁侦测日志！
        var writtenBlocksTotal = 0
        var lastSlotSelected = -1
        val fakePandaUltraBle = object : ExternalByteChannel {
            override var isOpen: Boolean = false
            override val transportType = ExternalTransportType.BLUETOOTH_BLE_GATT
            private var rxFrame: ByteArray = ByteArray(0)
            override fun open() { isOpen = true }
            override fun close() { isOpen = false }
            override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray = rxFrame.also { rxFrame = ByteArray(0) }

            override fun write(data: ByteArray, timeoutMs: Int) {
                val req = ChameleonUltraCodec.decodeFrame(data).getOrThrow()
                val respData: ByteArray = when (req.cmd) {
                    ChameleonUltraCodec.CMD_GET_APP_VERSION -> byteArrayOf(2, 1) // v2.1
                    ChameleonUltraCodec.CMD_GET_BATTERY_INFO -> byteArrayOf(0x10, 0x36, 95) // 4150mV, 95%
                    ChameleonUltraCodec.CMD_GET_DEVICE_MODE -> byteArrayOf(0x00) // Emulator
                    ChameleonUltraCodec.CMD_GET_ACTIVE_SLOT -> byteArrayOf(11) // Slot #12 (0-based 11)
                    ChameleonUltraCodec.CMD_SET_ACTIVE_SLOT -> {
                        lastSlotSelected = req.data[0].toInt() and 0xFF
                        ByteArray(0)
                    }
                    ChameleonUltraCodec.CMD_MF1_WRITE_EMU_BLOCK_DATA -> {
                        val blkCount = (req.data.size - 1) / 16
                        writtenBlocksTotal += blkCount
                        ByteArray(0)
                    }
                    ChameleonUltraCodec.CMD_MF1_GET_DETECTION_COUNT -> byteArrayOf(0, 0, 0, 1)
                    ChameleonUltraCodec.CMD_MF1_GET_DETECTION_LOG -> {
                        // 18 bytes: block=7 (sector 1), flags=0x01 (KeyB), uid=A1B2C3D4, nt=11223344, nr=55667788, ar=99AABBCC
                        ("0701" + "A1B2C3D4" + "11223344" + "55667788" + "99AABBCC").hexToByteArray()
                    }
                    else -> ByteArray(0)
                }
                rxFrame = ChameleonUltraCodec.encodeFrame(req.cmd, respData, ChameleonUltraCodec.STATUS_DEVICE_SUCCESS)
            }
        }

        val ultraDriver = ChameleonAndPandaUnifiedDriver(fakePandaUltraBle, ExternalReaderModel.PANDA_GEN3_ULTRA)
        val st = ultraDriver.initializeAndReadStatus()
        assertEquals("v2.1", st.firmwareVersion)
        assertEquals(95, st.batteryPercent)
        assertEquals(16, ultraDriver.model.maxHfEmulationSlots)

        // 上传完整 1K 64 块扇区镜像到熊猫3代Ultra 的第 12 号硬件卡槽！
        val slotTestKey = "112233445566"
        val sampleDump = MifareClassicEngine().readFullDump(
            SimulatedMifare1KTagHandle("A1B2C3D4".hexToByteArray(), initialTrailerKey6 = slotTestKey.hexToByteArray()),
            listOf(slotTestKey)
        ).getOrThrow()
        val uploadMsg = ultraDriver.uploadMifareDumpToSlot(12, sampleDump, "小区单元门加密卡").getOrThrow()
        assertEquals(11, lastSlotSelected)
        assertEquals(64, writtenBlocksTotal)
        assertTrue(uploadMsg.contains("卡槽 #12"))

        // 上传低频 125kHz ID 到卡槽 #5 + 开启 Amiibo 无限刷换号
        assertTrue(ultraDriver.uploadLfIdToSlot(5, "0102030405".hexToByteArray(), "地库道闸ID").isSuccess)
        assertTrue(ultraDriver.setAmiiboAutoRotateUid(3, true).isSuccess)

        // 拉取门禁头认证日志校验
        val logs = ultraDriver.readAuthDetectionLogs()
        assertEquals(1, logs.size)
        assertEquals(1, logs.single().sectorNumber)
        assertTrue(logs.single().isKeyB)
        assertEquals("11223344", logs.single().tagChallengeNtHex)
    }

    @Test
    fun `30 test All 11 External Device Models including 532Pro PixlJs AutoClassifier and Classic Chameleon RevG`() {
        assertEquals(11, ExternalReaderModel.entries.size)
        assertEquals(ExternalReaderModel.PIXL_JS, ExternalDeviceAutoClassifier.guessFromBluetoothName("Pixl.js"))
        assertEquals(ExternalReaderModel.PIXL_JS, ExternalDeviceAutoClassifier.guessFromBluetoothName("Allmiibo"))
        assertEquals(ExternalReaderModel.PIXL_JS, ExternalDeviceAutoClassifier.guessFromBluetoothName("AmiiboLink"))
        assertEquals(ExternalReaderModel.CHAMELEON_ULTRA, ExternalDeviceAutoClassifier.guessFromUsb(0x6868, 0x8686, "ChameleonUltra", 2))
        assertEquals(ExternalReaderModel.PANDA_GEN3_ULTRA, ExternalDeviceAutoClassifier.guessFromBluetoothName("PCR Panda V3.0 Ultra"))
        assertEquals(ExternalReaderModel.PANDA_GEN3_PRO, ExternalDeviceAutoClassifier.guessFromBluetoothName("熊猫3代Pro-BLE"))
        // 验证用户实机场景：不含 Panda 字样的第三方 GP3 / GP3.0 / GP3-Lite 以及 PCR532 识别
        assertEquals(ExternalReaderModel.PANDA_GEN3_PRO, ExternalDeviceAutoClassifier.guessFromBluetoothName("GP3.0"))
        assertEquals(ExternalReaderModel.PANDA_GEN3_PRO, ExternalDeviceAutoClassifier.guessFromBluetoothName("GP3-BLE"))
        assertEquals(ExternalReaderModel.CHAMELEON_ULTRA, ExternalDeviceAutoClassifier.guessFromBluetoothName("GP3-Lite"))
        assertEquals(ExternalReaderModel.PANDA_GEN3_ULTRA, ExternalDeviceAutoClassifier.guessFromBluetoothName("GP3 Ultra"))
        assertEquals(ExternalReaderModel.PANDA_GEN2, ExternalDeviceAutoClassifier.guessFromBluetoothName("PCR GP V2.0"))
        assertEquals(ExternalReaderModel.PANDA_YOUTH, ExternalDeviceAutoClassifier.guessFromBluetoothName("Panda Youth 青春版"))
        assertEquals(ExternalReaderModel.READER_532_PRO, ExternalDeviceAutoClassifier.guessFromBluetoothName("PCR532 Pro"))
        assertEquals(ExternalReaderModel.READER_532_PRO, ExternalDeviceAutoClassifier.guessFromBluetoothName("NFC PRO"))
        assertEquals(ExternalReaderModel.READER_532_PRO, ExternalDeviceAutoClassifier.guessFromUsb(0x1A86, 0x7523, "PCR532 Pro Dual", 255))
        assertEquals(ExternalReaderModel.READER_532, ExternalDeviceAutoClassifier.guessFromBluetoothName("PCR532-BT"))
        assertEquals(ExternalReaderModel.READER_654, ExternalDeviceAutoClassifier.guessFromUsb(0x072F, 0x2200, "PN654 Reader", 11))
        assertEquals(ExternalReaderModel.READER_122, ExternalDeviceAutoClassifier.guessFromUsb(0x072F, 0x2200, "ACR122U PICC", 11))
        assertEquals(ExternalReaderModel.READER_532, ExternalDeviceAutoClassifier.guessFromUsb(0x1A86, 0x7523, "USB2.0-Serial", 255))
        assertEquals(ExternalReaderModel.CHAMELEON_CLASSIC, ExternalDeviceAutoClassifier.guessFromUsb(0x16D0, 0x04B2, "ChameleonMini", 2))

        // 验证经典变色龙 RevG AT ASCII 协议交互
        val asciiChannel = object : ExternalByteChannel {
            override var isOpen: Boolean = false
            override val transportType = ExternalTransportType.USB_OTG_SERIAL
            private var lastReply = ""
            override fun open() { isOpen = true }
            override fun close() { isOpen = false }
            override fun write(data: ByteArray, timeoutMs: Int) {
                val cmd = String(data).trim()
                lastReply = when {
                    cmd == "VERSION?" -> "101:OK WITH TEXT\r\nChameleonMini RevG 2.0\r\n"
                    cmd == "SETTING?" -> "101:OK WITH TEXT\r\n2\r\n"
                    cmd.startsWith("SETTING=") -> "100:OK\r\n"
                    cmd == "GETUID" -> "101:OK WITH TEXT\r\n11223344\r\n"
                    else -> "100:OK\r\n"
                }
            }
            override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray = lastReply.toByteArray()
        }
        val revG = ChameleonClassicAsciiDriver(asciiChannel)
        val st = revG.initializeAndReadStatus()
        assertEquals(2, st.activeSlotIndex1Based)
        assertEquals("11223344", revG.scanHf14aTag()!!.uid.toHexString())
    }

    @Test
    fun `31 test ExternalHandshakeProber Stage-2 Auto Detection over Anonymous CH340 and PN532 HALT Reselect`() {
        // 场景 A：一根无名的 CH340 OTG 线（初判为 READER_532），背后实际是一台 16 槽「熊猫3代Pro」
        val anonymousCh340Panda3Pro = object : ExternalByteChannel {
            override var isOpen: Boolean = false
            override val transportType = ExternalTransportType.USB_OTG_SERIAL
            private var rx: ByteArray = ByteArray(0)
            override fun open() { isOpen = true }
            override fun close() { isOpen = false }
            override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray = rx.also { rx = ByteArray(0) }
            override fun write(data: ByteArray, timeoutMs: Int) {
                val decoded = ChameleonUltraCodec.decodeFrame(data).getOrNull() ?: return
                rx = when (decoded.cmd) {
                    ChameleonUltraCodec.CMD_GET_APP_VERSION ->
                        ChameleonUltraCodec.encodeFrame(decoded.cmd, byteArrayOf(3, 0), ChameleonUltraCodec.STATUS_DEVICE_SUCCESS)
                    ChameleonUltraCodec.CMD_GET_SLOT_INFO ->
                        // 16 槽 * 4 字节 = 64 字节载荷 -> 自动识别为 16 槽 PANDA_GEN3_PRO！
                        ChameleonUltraCodec.encodeFrame(decoded.cmd, ByteArray(64), ChameleonUltraCodec.STATUS_DEVICE_SUCCESS)
                    else -> ByteArray(0)
                }
            }
        }
        val (probedDriverA, reportA) = ExternalHandshakeProber.probeChannelAndCreateDriver(anonymousCh340Panda3Pro, ExternalReaderModel.READER_532)
        assertTrue(reportA.stage2HandshakeVerified)
        assertEquals(ExternalReaderModel.PANDA_GEN3_PRO, probedDriverA.model)

        // 场景 B：无名 CH340 背后是一台「532Pro 双频读卡器」（PN532 + AA BB 低频协处理器），同时验证 M1 错密 HALT 自动重选卡
        var reselectCount = 0
        val anonymousCh340532Pro = object : ExternalByteChannel {
            override var isOpen: Boolean = false
            override val transportType = ExternalTransportType.USB_OTG_SERIAL
            private var rx: ByteArray = ByteArray(0)
            override fun open() { isOpen = true }
            override fun close() { isOpen = false }
            override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray = rx.also { rx = ByteArray(0) }
            override fun write(data: ByteArray, timeoutMs: Int) {
                if (data.size >= 4 && data[0] == 0xAA.toByte() && data[1] == 0xBB.toByte()) {
                    rx = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0x02, 0x00, 0x02)
                    return
                }
                val d4 = data.indexOfFirst { it == 0xD4.toByte() }
                if (d4 < 0) return
                val cmd = data[d4 + 1].toInt() and 0xFF
                val args = data.copyOfRange(d4 + 2, data.size - 2)
                val payload = when (cmd) {
                    0x14 -> ByteArray(0)
                    0x02 -> byteArrayOf(0x32, 0x01, 0x06, 0x07)
                    0x4A -> { reselectCount++; byteArrayOf(0x01, 0x01, 0x00, 0x04, 0x08, 0x04, 1, 2, 3, 4) }
                    0x40 -> {
                        val key = args.copyOfRange(3, 9).toHexString()
                        if (key == "FFFFFFFFFFFF") byteArrayOf(0x00) else byteArrayOf(0x14) // 0x14 = Auth Error -> triggers HALT
                    }
                    else -> ByteArray(0)
                }
                val bodyLen = 2 + payload.size
                val lcs = ((-bodyLen) and 0xFF).toByte()
                var sum = 0xD5 + ((cmd + 1) and 0xFF)
                payload.forEach { sum += (it.toInt() and 0xFF) }
                val dcs = ((-sum) and 0xFF).toByte()
                rx = Pn532FrameCodec.ACK_FRAME +
                    byteArrayOf(0x00, 0x00, 0xFF.toByte(), bodyLen.toByte(), lcs, 0xD5.toByte(), (cmd + 1).toByte()) +
                    payload + byteArrayOf(dcs, 0x00)
            }
        }
        val (probedDriverB, reportB) = ExternalHandshakeProber.probeChannelAndCreateDriver(anonymousCh340532Pro, ExternalReaderModel.READER_532)
        assertTrue(reportB.stage2HandshakeVerified)
        assertEquals(ExternalReaderModel.READER_532_PRO, probedDriverB.model)

        // 验证错误密钥认证失败后自动触发 InListPassiveTarget (0x4A) 唤醒选卡防 HALT 卡死
        assertFalse(probedDriverB.mifareAuthenticate(4, "112233445566".hexToByteArray(), false, byteArrayOf(1, 2, 3, 4)))
        assertEquals(1, reselectCount)
        assertTrue(probedDriverB.mifareAuthenticate(4, "FFFFFFFFFFFF".hexToByteArray(), false, byteArrayOf(1, 2, 3, 4)))
    }

    @Test
    fun `32 test Standardized 6-Layer Card Classification Engine and Rulebook Evidence`() = runBlocking {
        assertEquals(12, CardProductClassifier.BUILT_IN_CATEGORIES.size)
        assertEquals(12, CardProductClassifier.STANDARD_RULEBOOK.size)

        // L1 交通卡自动分类与标准号检验
        val tUnionReport = TagInspector().inspect(SimulatedTUnionTransitTagHandle(), emptyList())
        val tUnionEv = CardProductClassifier.classifyInspectedReportDetailed(tUnionReport)
        assertEquals("TRANSIT_CITY", tUnionEv.categoryCode)
        assertEquals("STD-L1-TRANSIT-CPU", tUnionEv.ruleId)
        assertTrue(tUnionEv.standardReference.contains("JT/T 978"))

        // L5 低频 125kHz ID 门禁卡自动分类检验
        val lfEv = CardProductClassifier.classifyLfIdCardDetailed(
            LfIdCardScanResult(LfIdCardFormat.EM410X_125KHZ, "0102030405", "0016909061", "FC=3, ID=1029", 125, "EM4100")
        )
        assertEquals("LF_ID_ACCESS", lfEv.categoryCode)
        assertEquals("STD-L5-LF-ID", lfEv.ruleId)

        // L6 纯 UID 门禁卡 vs 加密扇区梯控卡自动区分检验
        val userKey = "0A0B0C0D0E0F"
        val plainM1Report = TagInspector().inspect(
            SimulatedMifare1KTagHandle("11223344".hexToByteArray(), initialTrailerKey6 = userKey.hexToByteArray()),
            listOf(userKey)
        )
        val plainEv = CardProductClassifier.classifyInspectedReportDetailed(plainM1Report)
        assertEquals("ACCESS_DOOR", plainEv.categoryCode)
        assertEquals("STD-L6-HF-UID-ACCESS", plainEv.ruleId)
    }

    @Test
    fun `33 test Zero Built-in Keys Policy Open Custom Reader Profile Raw Opcode PassThrough and Solver Bridge`() = runBlocking {
        // 1. 强制断言「0 条内置密钥」铁律：代码常量为空列表，assets/default_public_keys.keys 解析后同样为 0 条！
        assertTrue(DumpAndKeyCodec.STANDARD_PUBLIC_KEYS.isEmpty())
        val assetsKeyFile = java.io.File("app/src/main/assets/default_public_keys.keys").let {
            if (it.exists()) it else java.io.File("/home/user/NFCToolbox/app/src/main/assets/default_public_keys.keys")
        }
        assertTrue(DumpAndKeyCodec.parseKeyDictionaryText(assetsKeyFile.readText()).isEmpty())

        // 2. 验证 GP3 / ChameleonUltra 侦测日志无损导出为标准 .mfkey32.log + 外部自定义算密插件桥接（不内置算法、绝不封锁对接）
        val entries = listOf(
            ReaderAuthDetectionEntry(7, 1, false, false, "A1B2C3D4", "11223344", "55667788", "99AABBCC"),
            ReaderAuthDetectionEntry(7, 1, false, false, "A1B2C3D4", "AABBCCDD", "EEFF0011", "22334455")
        )
        val mfkeyLog = ExternalKeyRecoveryBridge.exportDetectionLogsAsMfkey32Text(entries)
        assertTrue(mfkeyLog.contains("Sec 1 key A cuid A1B2C3D4 nt0 11223344 nr0 55667788 ar0 99AABBCC nt1 AABBCCDD nr1 EEFF0011 ar1 22334455"))

        ExternalKeyRecoveryBridge.registeredPlugin = ExternalKeySolverPlugin { req ->
            assertEquals("A1B2C3D4", req.uidHex)
            ExternalSolverResponseBundle(recoveredKeysHex = listOf("1A2B3C4D5E6F"))
        }
        try {
            val solved = ExternalKeyRecoveryBridge.dispatchToUserConfiguredSolver(
                ExternalSolverRequestBundle("MFKEY32_DETECTION_LOGS", "A1B2C3D4", detectionEntries = entries)
            ).getOrThrow()
            assertEquals(listOf("1A2B3C4D5E6F"), solved)
        } finally {
            ExternalKeyRecoveryBridge.registeredPlugin = null
        }

        // 3. 验证底层任意自定义指令码零封锁直通（如直接调用 GP3/ChameleonUltra 固件侧 CMD 2002 / 2003 / 任意扩展指令）
        val rawDriverChannel = object : ExternalByteChannel {
            override var isOpen: Boolean = true
            override val transportType = ExternalTransportType.VIRTUAL_SIMULATED
            private var rx = ByteArray(0)
            override fun open() { isOpen = true }
            override fun close() { isOpen = false }
            override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray = rx.also { rx = ByteArray(0) }
            override fun write(data: ByteArray, timeoutMs: Int) {
                val f = ChameleonUltraCodec.decodeFrame(data).getOrThrow()
                rx = ChameleonUltraCodec.encodeFrame(f.cmd, byteArrayOf(0x01, 0x02), ChameleonUltraCodec.STATUS_DEVICE_SUCCESS)
            }
        }
        val drv = ChameleonAndPandaUnifiedDriver(rawDriverChannel, ExternalReaderModel.PANDA_GEN3_PRO)
        val customResp = drv.executeRawCustomCommand(2003, byteArrayOf(0x60, 0x04))
        assertEquals("0102", customResp.toHexString())

        // 4. 验证用户自定义机组参数不设限 & 专家无限制模式放行开关
        val customProfile = UserCustomReaderProfile(
            profileId = "my_diy_gp3",
            displayName = "自制第三方 GP3 32槽魔改版",
            protocolFamily = ExternalProtocolFamily.CHAMELEON_ULTRA_EXTENDED,
            serialBaudRate = 460800,
            customBleServiceUuid = "0000FFF0-0000-1000-8000-00805F9B34FB",
            maxHfSlots = 32
        )
        assertEquals(460800, customProfile.serialBaudRate)
        assertEquals(32, customProfile.maxHfSlots)
    }

    @Test
    fun `34 test Gen4 GUI Ultimate Magic Card Classic Ultralight DESFire Shadow Block0Writable and Anti-Brick Guards`() {
        // 0. 验证「0 内置密码」铁律：未填写密码时必须拒绝，绝不私自使用任何硬编码默认密码
        val emptyReq = Gen4GuiConfigRequest()
        assertEquals("", emptyReq.password4Hex)
        val simGen4 = SimulatedGen4MagicTagHandle(initialPassword4Hex = "A1B2C3D4")
        assertTrue(Gen4UltimateMagicEngine.executeGen4GuiConfig(simGen4, emptyReq).isFailure)

        // 1. 验证高危防变砖拦截：SAK=04 (级联位错误)、ATQA=4000 (PM3 0040 死锁)、SAK=20 无 ATS 均必须被拦截
        assertTrue(
            Gen4UltimateMagicEngine.executeGen4GuiConfig(
                simGen4, emptyReq.copy(password4Hex = "A1B2C3D4", sakHex = "04")
            ).isFailure
        )
        assertTrue(
            Gen4UltimateMagicEngine.executeGen4GuiConfig(
                simGen4, emptyReq.copy(password4Hex = "A1B2C3D4", atqaHex = "4000")
            ).isFailure
        )
        assertTrue(
            Gen4UltimateMagicEngine.executeGen4GuiConfig(
                simGen4, emptyReq.copy(password4Hex = "A1B2C3D4", mifareFamily = Gen4MifareFamily.DESFIRE, sakHex = "20", atsHex = "")
            ).isFailure
        )

        // 2. 验证 Classic 4B 全参数烧录（100% 复现截图字段：Classic + 4B + Shadow ON + SAK 08 + ATQA 0400 + Factory Info + Block0Writable + Blocks 64）
        val classicReq = Gen4GuiConfigRequest(
            mifareFamily = Gen4MifareFamily.CLASSIC,
            uidLength = Gen4UidLength.BYTES_4,
            shadowMode = Gen4ShadowMode.ON,
            uidHex = "DEADBEEF",
            sakHex = "08",
            atqaHex = "0400",
            atsHex = "",
            factoryInfoHex = "1122334455667788",
            block0Writable = true,
            password4Hex = "A1B2C3D4",
            blocksCount = 64
        )
        val execClassic = Gen4UltimateMagicEngine.executeGen4GuiConfig(simGen4, classicReq).getOrThrow()
        assertTrue(execClassic.cliEquivalentCommands.any { it.contains("CFA1B2C3D4CF00") })
        assertTrue(simGen4.block0DirectWritable)

        val readbackClassic = Gen4UltimateMagicEngine.readGen4Config(simGen4, "A1B2C3D4").getOrThrow()
        assertEquals(Gen4MifareFamily.CLASSIC, readbackClassic.mifareFamily)
        assertEquals(Gen4UidLength.BYTES_4, readbackClassic.uidLength)
        assertEquals(Gen4ShadowMode.ON, readbackClassic.shadowMode)
        assertEquals("DEADBEEF", readbackClassic.uidHex)
        assertEquals("08", readbackClassic.sakHex)
        assertEquals("0400", readbackClassic.atqaWireHex)
        assertEquals("1122334455667788", readbackClassic.factoryInfoHex)
        assertEquals(64, readbackClassic.blocksCount)

        // 3. 验证切换为 Ultralight / NTAG215 7B UID 模式（双 BCC 自动计算 + GET_VERSION 烧录）
        val ulReq = Gen4UltimateMagicEngine.recommendPreset(
            Gen4GuiConfigRequest(
                mifareFamily = Gen4MifareFamily.ULTRALIGHT,
                ultralightSubMode = Gen4UltralightSubMode.NTAG,
                shadowMode = Gen4ShadowMode.IGNORE,
                uidHex = "04E10CDA993C80",
                password4Hex = "A1B2C3D4"
            )
        )
        Gen4UltimateMagicEngine.executeGen4GuiConfig(simGen4, ulReq).getOrThrow()
        val readbackUl = Gen4UltimateMagicEngine.readGen4Config(simGen4, "A1B2C3D4").getOrThrow()
        assertEquals(Gen4MifareFamily.ULTRALIGHT, readbackUl.mifareFamily)
        assertEquals(Gen4UltralightSubMode.NTAG, readbackUl.ultralightSubMode)
        assertEquals(Gen4ShadowMode.IGNORE, readbackUl.shadowMode)
        assertEquals("04E10CDA993C80", readbackUl.uidHex)
        assertEquals("0004040201001103", readbackUl.ulVersion8Hex)

        // 4. 验证修改 Gen4 4B 后门密码 (`CF <old> FE <new>`) 与统一探测
        Gen4UltimateMagicEngine.changeGen4Password(simGen4, "A1B2C3D4", "55667788").getOrThrow()
        assertEquals(
            MagicCardGeneration.GEN4_ULTIMATE_GTU,
            MagicCardOps.detectMagicCardGeneration(simGen4, emptyList(), optionalGen4Password4Hex = "55667788")
        )
    }

    @Test
    fun `35 test PixlJs BLE VFS chunked upload download metadata and AmiiboLink wireless flash`() {
        val virtualVfsFiles = mutableMapOf<String, ByteArray>()
        val virtualVfsMeta = mutableMapOf<String, PixlFileMeta>()
        var openedPath = ""
        var openedWriteBuf = java.io.ByteArrayOutputStream()

        val pixlChannel = object : ExternalByteChannel {
            override var isOpen: Boolean = true
            override val transportType = ExternalTransportType.BLUETOOTH_BLE_GATT
            private val rxFrames = ArrayDeque<ByteArray>()

            override fun open() { isOpen = true }
            override fun close() { isOpen = false }
            override fun readAvailable(maxBytes: Int, timeoutMs: Int): ByteArray =
                if (rxFrames.isEmpty()) ByteArray(0) else rxFrames.removeFirst()

            override fun write(data: ByteArray, timeoutMs: Int) {
                // AmiiboLink 兼容帧应答
                if (data.size >= 2 && (data[0].toInt() and 0xFF) in setOf(0xA1, 0xA0, 0xAC, 0xAB, 0xDD, 0xBC, 0xCC)) {
                    rxFrames.addLast(byteArrayOf(0xB2.toByte(), 0xA2.toByte()))
                    return
                }
                val bb = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                val cmd = bb.get().toInt() and 0xFF
                bb.get() // status
                val chunk = bb.short.toInt() and 0xFFFF
                when (cmd) {
                    PixlProtoCodec.CMD_GET_VERSION -> {
                        val payload = PixlProtoCodec.encodeLengthPrefixedUtf8("2.12.0-OLED") +
                            PixlProtoCodec.encodeLengthPrefixedUtf8("E7:11:22:33:44:55")
                        rxFrames.addLast(PixlProtoCodec.buildFrame(cmd, 0, 0, payload))
                    }
                    PixlProtoCodec.CMD_VFS_GET_DRIVE_LIST -> {
                        val namePart = PixlProtoCodec.encodeLengthPrefixedUtf8("SPI Flash")
                        val buf = java.nio.ByteBuffer.allocate(1 + 1 + 1 + namePart.size + 8).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                        buf.put(1) // 1 drive
                        buf.put(0) // status ok
                        buf.put('E'.code.toByte())
                        buf.put(namePart)
                        buf.putInt(2 * 1024 * 1024)
                        buf.putInt(128 * 1024)
                        rxFrames.addLast(PixlProtoCodec.buildFrame(cmd, 0, 0, buf.array()))
                    }
                    PixlProtoCodec.CMD_VFS_OPEN_FILE -> {
                        openedPath = PixlProtoCodec.readLengthPrefixedUtf8(bb)
                        val mode = bb.get().toInt() and 0xFF
                        if (mode == PixlProtoCodec.OPEN_MODE_WRITE_CREATE_TRUNC) {
                            openedWriteBuf = java.io.ByteArrayOutputStream()
                        }
                        rxFrames.addLast(PixlProtoCodec.buildFrame(cmd, 0, 0, byteArrayOf(0xA1.toByte())))
                    }
                    PixlProtoCodec.CMD_VFS_WRITE_FILE -> {
                        bb.get() // file_id
                        val slice = ByteArray(bb.remaining())
                        bb.get(slice)
                        openedWriteBuf.write(slice)
                        rxFrames.addLast(PixlProtoCodec.buildFrame(cmd, 0, chunk))
                    }
                    PixlProtoCodec.CMD_VFS_CLOSE_FILE -> {
                        if (openedWriteBuf.size() > 0) {
                            virtualVfsFiles[openedPath] = openedWriteBuf.toByteArray()
                            openedWriteBuf = java.io.ByteArrayOutputStream()
                        }
                        rxFrames.addLast(PixlProtoCodec.buildFrame(cmd, 0, 0, byteArrayOf(0xA1.toByte())))
                    }
                    PixlProtoCodec.CMD_VFS_READ_FILE -> {
                        val content = virtualVfsFiles[openedPath] ?: ByteArray(0)
                        // 模拟服务端按 200B 分片返回并携带 0x8000 续传标志！
                        var off = 0
                        var idx = 0
                        while (off < content.size) {
                            val len = minOf(200, content.size - off)
                            val more = (off + len) < content.size
                            val chField = if (more) (idx or 0x8000) else idx
                            rxFrames.addLast(PixlProtoCodec.buildFrame(cmd, 0, chField, content.copyOfRange(off, off + len)))
                            off += len
                            idx++
                        }
                    }
                    PixlProtoCodec.CMD_VFS_UPDATE_META -> {
                        val p = PixlProtoCodec.readLengthPrefixedUtf8(bb)
                        virtualVfsMeta[p] = PixlProtoCodec.decodeMeta(bb)
                        rxFrames.addLast(PixlProtoCodec.buildFrame(cmd, 0, 0))
                    }
                    PixlProtoCodec.CMD_VFS_READ_FOLDER -> {
                        val out = java.io.ByteArrayOutputStream()
                        for ((p, bytes) in virtualVfsFiles) {
                            val fn = p.substringAfterLast('/')
                            out.write(PixlProtoCodec.encodeLengthPrefixedUtf8(fn))
                            val sb = java.nio.ByteBuffer.allocate(5).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                            sb.putInt(bytes.size).put(0)
                            out.write(sb.array())
                            out.write(PixlProtoCodec.encodeMeta(virtualVfsMeta[p] ?: PixlFileMeta()))
                        }
                        rxFrames.addLast(PixlProtoCodec.buildFrame(cmd, 0, 0, out.toByteArray()))
                    }
                }
            }
        }

        // 1. 验证阶段二自动探测识别 Pixl.js VFS 协议
        val (probedDriver, probeRep) = ExternalHandshakeProber.probeChannelAndCreateDriver(pixlChannel, ExternalReaderModel.PIXL_JS)
        assertTrue(probeRep.stage2HandshakeVerified)
        assertEquals(ExternalReaderModel.PIXL_JS, probedDriver.model)

        val pixl = probedDriver as PixlJsAndAmiiboLinkDriver
        val status = pixl.initializeAndReadStatus()
        assertEquals("2.12.0-OLED", status.firmwareVersion)

        // 2. 验证 540 字节 .bin 跨多包 (242B + 242B + 56B) 分片上传 + 备注元数据 + 分片下载 (0x8000 重组) 逐字节一致！
        val sampleBin540 = ByteArray(540) { (it * 7 + 3).toByte() }
        pixl.uploadPixlFile(
            targetPath = "E:/amiibo/link_totk.bin",
            fileBytes = sampleBin540,
            optionalMeta = PixlFileMeta(notes = "塞尔达传说·林克", hidden = false, amiiboHeadU32 = 0x01000000L, amiiboTailU32 = 0x04180902L)
        ).getOrThrow()

        val folderItems = pixl.listPixlFolder("E:/amiibo").getOrThrow()
        assertEquals(1, folderItems.size)
        assertEquals("link_totk.bin", folderItems.single().name)
        assertEquals("塞尔达传说·林克", folderItems.single().meta.notes)

        val downloaded = pixl.downloadPixlFile("E:/amiibo/link_totk.bin").getOrThrow()
        assertArrayEquals(sampleBin540, downloaded)

        // 3. 验证 AmiiboLink 无线直刷模式与无限刷随机 UID 切换
        assertTrue(pixl.setAmiiboLinkMode(AmiiboLinkWorkMode.RANDOM_UID_AUTO).isSuccess)
        assertTrue(pixl.uploadNtag215ViaAmiiboLink(sampleBin540).isSuccess)
    }

    @Test
    fun `36 test MTools HEX Calculator Data Syntax Highlighter Terminal CLI Snippets and Dump-to-Keys`() {
        // 1. HEX 计算器：验证 ISO14443-A CRC (`30 00` -> `02 A8`)、XOR、LRC 及值块自动识别
        val calc14a = HexAndCrcCalculatorEngine.analyzeHex("3000").getOrThrow()
        assertEquals("02A8", calc14a.crc16Iso14443ALittleEndianHex)
        assertEquals("30", calc14a.xor1ByteHex)
        assertEquals("D0", calc14a.twosComplementLrcHex)

        val vbHex = HexAndCrcCalculatorEngine.buildM1ValueBlockHex(value = 12800, addressByte = 0x05)
        val calcVb = HexAndCrcCalculatorEngine.analyzeHex(vbHex).getOrThrow()
        assertTrue(calcVb.decodedValueBlockSummaryZh!!.contains("12800"))

        // 2. 数据高亮引擎：验证 Block 0 正确 BCC vs 错误 BCC 红色告警，以及扇区尾块 4 段语义切分
        val goodB0 = "01020304040804001122334455667788" // 01^02^03^04 = 04
        val badB0 = "01020304FF0804001122334455667788"
        val spansGood = DumpByteSyntaxHighlighter.highlightMifareBlock(0, 0, 4, goodB0)
        val spansBad = DumpByteSyntaxHighlighter.highlightMifareBlock(0, 0, 4, badB0)
        assertEquals(DumpByteRole.BCC_VALID, spansGood[1].role)
        assertEquals(DumpByteRole.BCC_INVALID_ERROR, spansBad[1].role)

        val trailerSpans = DumpByteSyntaxHighlighter.highlightMifareBlock(1, 3, 4, "112233445566FF078069AABBCCDDEEFF")
        assertEquals(listOf(DumpByteRole.KEY_A, DumpByteRole.ACCESS_BITS_VALID, DumpByteRole.GPB_USER_BYTE, DumpByteRole.KEY_B), trailerSpans.map { it.role })

        // 3. 终端 CLI + 指令片段 `${UID}` / `${PWD}` 变量替换执行
        val simGen4 = SimulatedGen4MagicTagHandle(initialPassword4Hex = "13572468")
        val snippet = CommandSnippet(
            title = "Gen4 读取指定卡片配置",
            cliCommandTemplate = "gen4 info \${PWD}"
        )
        val rendered = CliTerminalAndSnippetEngine.renderSnippetTemplate(snippet.cliCommandTemplate, mapOf("PWD" to "13572468"))
        val logEntry = CliTerminalAndSnippetEngine.executeCliCommand(rendered, activeTag = simGen4)
        assertTrue(logEntry.success)
        assertTrue(logEntry.messageZh.contains("Gen4 配置读取成功"))

        // 4. Dump -> Keys 从转储一键提取去重密钥（0 内置密钥，仅提取用户转储自有密钥）
        val dump = MifareCardDump(
            uidHex = "88776655",
            remark = "公司门禁",
            cardSizeBytes = 1024,
            sectors = listOf(
                MifareSectorData(0, listOf(goodB0, "00".repeat(16), "00".repeat(16), "A1B2C3D4E5F6FF0780691A2B3C4D5E6F"), keyAHex = "A1B2C3D4E5F6", keyBHex = "1A2B3C4D5E6F"),
                MifareSectorData(1, listOf("00".repeat(16), "00".repeat(16), "00".repeat(16), "A1B2C3D4E5F6FF078069998877665544"), keyAHex = "A1B2C3D4E5F6", keyBHex = "998877665544")
            )
        )
        val extractedKeys = MifareKeyIntelligence.extractUniqueKeysFromDump(dump)
        assertEquals(listOf("A1B2C3D4E5F6", "1A2B3C4D5E6F", "998877665544"), extractedKeys)
    }

    @Test
    fun `37 test Continuous Tag Scanner deduplication hit counter and Selective Partial Vault Backup`() {
        // 1. 连续标签扫描器去重计数 + CSV 导出
        val scanner = ContinuousTagScannerSession(deduplicateByUid = true)
        val inspector = TagInspector()
        val cardA = SimulatedMifare1KTagHandle(initialUid4 = "A1B2C3D4".hexToByteArray())
        val cardB = SimulatedNtag215TagHandle()
        scanner.recordInspectedTag(inspector.inspect(cardA, emptyList()))
        scanner.recordInspectedTag(inspector.inspect(cardA, emptyList())) // 同一张卡贴第 2 次
        scanner.recordInspectedTag(inspector.inspect(cardB, emptyList()))
        val snap = scanner.snapshot()
        assertEquals(2, snap.size)
        assertEquals(2, snap.first { it.uidHex == "A1B2C3D4" }.hitCount)
        assertTrue(scanner.exportCsv().contains("A1B2C3D4"))

        // 2. 部分数据备份 (`BackupScopeFilter`)：按模块勾选 + 按分组/单条 ID 挑拣 + 加密预览清单 + 子集恢复裁剪
        val fullSource = FullVaultSnapshot(
            categories = listOf(
                CardCategoryEntity("HOME", "家庭门禁", "home", 1, false),
                CardCategoryEntity("WORK", "公司工卡", "work", 2, false)
            ),
            readHistory = listOf(
                ReadHistoryEntity(id = 1, timestampMs = 1000L, uidHex = "11223344", cardTypeZh = "M1", categoryCode = "HOME", remark = "家", fullReportJson = "{}"),
                ReadHistoryEntity(id = 2, timestampMs = 2000L, uidHex = "55667788", cardTypeZh = "M1", categoryCode = "WORK", remark = "司", fullReportJson = "{}")
            ),
            keys = listOf(
                KeyDictionaryEntity(keyHex = "111122223333", groupName = "家庭组"),
                KeyDictionaryEntity(keyHex = "444455556666", groupName = "公司组")
            ),
            dumps = listOf(
                MifareDumpEntity(id = 101, title = "家门卡", uidHex = "11223344", cardSizeBytes = 1024, mctContent = "+Sector: 0", categoryCode = "HOME"),
                MifareDumpEntity(id = 102, title = "办公室卡", uidHex = "55667788", cardSizeBytes = 1024, mctContent = "+Sector: 0", categoryCode = "WORK")
            ),
            commandSnippets = listOf(
                CommandSnippet(snippetId = "s1", title = "读取版本", cliCommandTemplate = "hf 14a raw -s -c 60")
            )
        )

        // 仅勾选备份「公司组密钥 + 指定 ID=102 的办公室转储 + 指令片段」，完全排除家庭门禁与读卡历史！
        val partialScope = BackupScopeFilter(
            modules = setOf(BackupDataModule.MIFARE_KEYS, BackupDataModule.MIFARE_DUMPS, BackupDataModule.COMMAND_SNIPPETS),
            onlyKeyGroups = setOf("公司组"),
            onlyDumpIds = setOf(102L)
        )
        val partialSnap = EncryptedBackupCodec.filterSnapshot(fullSource, partialScope)
        assertTrue(partialSnap.isPartialBackup)
        assertEquals(0, partialSnap.readHistory.size)
        assertEquals(listOf("444455556666"), partialSnap.keys.map { it.keyHex })
        assertEquals(listOf(102L), partialSnap.dumps.map { it.id })
        assertEquals(1, partialSnap.commandSnippets.size)

        // AES-256-GCM 加密打包 -> 免落盘预览清单 -> 再次二次裁剪仅提取 COMMAND_SNIPPETS
        val encryptedPartial = EncryptedBackupCodec.encryptVaultToBytes(partialSnap, "VaultPass#2026")
        val decodedPartial = EncryptedBackupCodec.decryptVaultFromBytes(encryptedPartial, "VaultPass#2026")
        val manifest = EncryptedBackupCodec.summarizeSnapshot(decodedPartial)
        assertTrue(manifest.isPartialBackup)
        assertEquals(1, manifest.moduleItemCounts[BackupDataModule.MIFARE_DUMPS])
        assertEquals(1, manifest.moduleItemCounts[BackupDataModule.COMMAND_SNIPPETS])

        val snippetsOnly = EncryptedBackupCodec.filterSnapshot(decodedPartial, BackupScopeFilter.modulesOnly(BackupDataModule.COMMAND_SNIPPETS))
        assertEquals(0, snippetsOnly.dumps.size)
        assertEquals(1, snippetsOnly.commandSnippets.size)
    }
}

