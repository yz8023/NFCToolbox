package cn.nfctoolbox

import cn.nfctoolbox.cardops.NdefCapacityEstimator
import cn.nfctoolbox.domain.AlipayTouchAndRingEngine
import cn.nfctoolbox.domain.AlipayTouchSceneType
import cn.nfctoolbox.domain.AppSchemeAndMusicEngine
import cn.nfctoolbox.domain.MiniProgramPlatformType
import cn.nfctoolbox.domain.SocialBusinessCardEngine
import cn.nfctoolbox.domain.SocialCardPlatform
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.protocol.NdefCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V130FeaturesTest {

    @Test
    fun `alipay tap payment option toggles noT ntagtqp parameter cleanly`() {
        val withNot = AlipayTouchAndRingEngine.buildTapPaymentWithOption(
            rawPaymentQrOrCode = "https://qr.alipay.com/fkx1928374650abcdef12",
            includeNotTag = true
        ).getOrThrow()
        assertEquals(AlipayTouchSceneType.TAP_PAYMENT, withNot.sceneType)
        assertTrue(withNot.generatedOuterUrlOrScheme.startsWith("https://render.alipay.com/p/s/ulink/sn?s=dc&scheme="))
        assertTrue("Encoded outer ulink should include ntagtqp when enabled", withNot.generatedOuterUrlOrScheme.contains("ntagtqp"))
        assertEquals(2, withNot.records.size)

        val withoutNot = AlipayTouchAndRingEngine.buildTapPaymentWithOption(
            rawPaymentQrOrCode = "https://qr.alipay.com/fkx1928374650abcdef12",
            includeNotTag = false
        ).getOrThrow()
        assertFalse("Encoded outer ulink should omit ntagtqp when disabled", withoutNot.generatedOuterUrlOrScheme.contains("ntagtqp"))
    }

    @Test
    fun `alipay red packet nrps channel 30 char warning and nfc tools pro json export work accurately`() {
        val redPacket23 = AlipayTouchAndRingEngine.buildRedPacketRingFromInput("https://qr.alipay.com/00c1234567890abcdef1234").getOrThrow()
        assertEquals(AlipayTouchSceneType.RED_PACKET, redPacket23.sceneType)
        assertTrue(redPacket23.generatedOuterUrlOrScheme.startsWith("https://render.alipay.com/p/s/ulink/nrps?s=dc&scheme="))
        assertTrue(redPacket23.generatedOuterUrlOrScheme.contains("ntagtqp"))
        assertTrue("Red packet ulink + AAR should fit NTAG215", redPacket23.fitsNtag215)
        assertEquals(null, redPacket23.validationWarningZh)

        val virtual30 = AlipayTouchAndRingEngine.buildRedPacketRingFromInput("https://qr.alipay.com/123456789012345678901234567890").getOrThrow()
        assertNotNull("30-char electronic red packet should surface warning", virtual30.validationWarningZh)

        val exportedJson = AlipayTouchAndRingEngine.exportNfcToolsProProfileJson(listOf(redPacket23))
        assertTrue(exportedJson.contains("\"requestType\":\"2\""))
        assertTrue(exportedJson.contains("render.alipay.com/p/s/ulink/nrps"))
        assertTrue(exportedJson.contains("com.eg.android.AlipayGphone"))
    }

    @Test
    fun `alipay account qr and direct 2088 add friend builder produce valid ulink sn records`() {
        val qrFriend = AlipayTouchAndRingEngine.buildAccountOrAddFriendRing(
            qrOrProfileLink = "https://u.alipay.com/Az1234567890AbCdEfGh"
        ).getOrThrow()
        assertEquals(AlipayTouchSceneType.ACCOUNT_QR_OR_ADD_FRIEND, qrFriend.sceneType)
        assertTrue(qrFriend.generatedOuterUrlOrScheme.startsWith("https://render.alipay.com/p/s/ulink/sn?s=dc&scheme="))

        val directPidFriend = AlipayTouchAndRingEngine.buildAccountOrAddFriendRing(
            directUserId2088 = "2088123456789012",
            directLoginId = "13800138000"
        ).getOrThrow()
        assertTrue(directPidFriend.extractedQrUrl.contains("appId=20000186"))
        assertTrue(directPidFriend.extractedQrUrl.contains("actionType=addfriend"))
        assertTrue(directPidFriend.extractedQrUrl.contains("2088123456789012"))

        val badPid = AlipayTouchAndRingEngine.buildAccountOrAddFriendRing(directUserId2088 = "12345")
        assertTrue(badPid.isFailure)
    }

    @Test
    fun `alipay express pickup food ordering and mini program builders cover all channels`() {
        val defaultExpress = AlipayTouchAndRingEngine.buildExpressPickupRing("").getOrThrow()
        assertEquals(AlipayTouchSceneType.EXPRESS_PICKUP, defaultExpress.sceneType)
        assertTrue(defaultExpress.generatedOuterUrlOrScheme.contains("ulink/dc0"))
        assertTrue(defaultExpress.extractedQrUrl.contains("2019010862863929"))

        val food = AlipayTouchAndRingEngine.buildFoodOrderingRing(
            tableOrderQrUrl = "https://m.keruyun.com/order?shopId=888&table=A12",
            tableRemark = "A12"
        ).getOrThrow()
        assertEquals(AlipayTouchSceneType.FOOD_ORDERING, food.sceneType)
        assertEquals("桌号:A12", food.extractedCodeToken)
        assertTrue(food.generatedOuterUrlOrScheme.startsWith("https://render.alipay.com/p/s/ulink/dc0?s=dc&scheme="))

        val alipayMini = AlipayTouchAndRingEngine.buildMiniProgramTag(
            platform = MiniProgramPlatformType.ALIPAY_MINI_APP,
            appIdOrRawScheme = "2021001122334455",
            pagePath = "pages/index/index",
            queryParams = "storeId=1001"
        ).getOrThrow()
        assertEquals(AlipayTouchSceneType.MINI_PROGRAM, alipayMini.sceneType)
        assertTrue(alipayMini.extractedQrUrl.startsWith("alipays://platformapi/startapp?appId=2021001122334455"))

        val wechatMini = AlipayTouchAndRingEngine.buildMiniProgramTag(
            platform = MiniProgramPlatformType.WECHAT_MINI_APP,
            appIdOrRawScheme = "weixin://dl/business/?t=AbCdEfGh123"
        ).getOrThrow()
        assertEquals("com.tencent.mm", wechatMini.targetAppPackage)
        assertTrue(wechatMini.records.isNotEmpty())
    }

    @Test
    fun `social and music homepage business card engine covers all 10 requested platforms`() {
        assertEquals(10, SocialCardPlatform.entries.size)

        val cases: List<Pair<SocialCardPlatform, String>> = listOf(
            SocialCardPlatform.XIAOHONGSHU_HOME to "https://www.xiaohongshu.com/user/profile/5f123456000000000100abcd",
            SocialCardPlatform.WEIBO_HOME to "https://weibo.com/u/1669879400",
            SocialCardPlatform.BILIBILI_SPACE to "https://space.bilibili.com/946974",
            SocialCardPlatform.KUAISHOU_HOME to "https://www.kuaishou.com/profile/3x89abcdef",
            SocialCardPlatform.QQ_MUSIC_HOME to "https://y.qq.com/n/ryqq/singer/0025NhlN2yWrP4",
            SocialCardPlatform.NETEASE_MUSIC_HOME to "https://music.163.com/#/artist?id=6452",
            SocialCardPlatform.KUGOU_SINGER_HOME to "https://m.kugou.com/singer/info/3520/",
            SocialCardPlatform.KUGOU_CONCEPT_SINGER_HOME to "3520",
            SocialCardPlatform.QISHUI_MUSIC_HOME to "https://qishui.douyin.com/s/iAbCdEfG/",
            SocialCardPlatform.BODIAN_MUSIC_HOME to "https://h5app.kuwo.cn/m/bodian/home?uid=998877"
        )

        for ((platform, sampleInput) in cases) {
            val built = SocialBusinessCardEngine.buildSocialHomepageRecords(
                platform = platform,
                rawUrlOrIdInput = sampleInput,
                preferDirectScheme = true,
                includeTargetAppAar = true
            ).getOrThrow()
            assertTrue("Platform ${platform.name} should generate at least 1 record", built.isNotEmpty())
            val rawBytes = NdefCodec.encodeModelsToNdefBytes(built)
            assertTrue("Platform ${platform.name} encoded NDEF must fit NTAG215", rawBytes.size <= 496)
        }

        val kugouStd = SocialBusinessCardEngine.buildSocialHomepageRecords(SocialCardPlatform.KUGOU_SINGER_HOME, "3520").getOrThrow()
        val kugouLite = SocialBusinessCardEngine.buildSocialHomepageRecords(SocialCardPlatform.KUGOU_CONCEPT_SINGER_HOME, "3520").getOrThrow()
        assertTrue(kugouStd.any { it is NdefRecordModel.AppLaunch && it.packageName == "com.kugou.android" })
        assertTrue(kugouLite.any { it is NdefRecordModel.AppLaunch && it.packageName == "com.kugou.android.lite" })
    }

    @Test
    fun `app launch with fallback download url encodes standard URL plus AAR pair for Android fallback`() {
        val launchWithFallback = NdefRecordModel.AppLaunch(
            packageName = "cn.wenyu.bodian",
            customSchemeUri = null,
            includeAar = true,
            fallbackDownloadUrl = "https://bodian.kuwo.cn/download",
            appDisplayName = "波点音乐"
        )
        val wireBytes = NdefCodec.encodeModelsToNdefBytes(listOf(launchWithFallback))
        val parsedBack = NdefCodec.decodeNdefBytesToModels(wireBytes)

        // Must encode strictly as Record 0 = Url(fallback) + Record 1 = AAR(pkg) so uninstalled phones open download URL!
        assertEquals(2, parsedBack.size)
        val rec0 = parsedBack[0] as? NdefRecordModel.Url
        val rec1 = parsedBack[1] as? NdefRecordModel.AppLaunch
        assertNotNull(rec0)
        assertNotNull(rec1)
        assertEquals("https://bodian.kuwo.cn/download", rec0!!.url)
        assertEquals("cn.wenyu.bodian", rec1!!.packageName)
    }

    @Test
    fun `nfc text message capacity estimator computes accurate UTF8 bytes and Chinese char budgets`() {
        val emptySummary = NdefCapacityEstimator.estimatePlainTextCapacity("")
        assertTrue(emptySummary.ntag213RemainingTextBytes > 0)
        assertTrue(emptySummary.ntag213MaxChineseChars in 43..46)
        assertTrue(emptySummary.ntag215MaxChineseChars in 160..165)
        assertTrue(emptySummary.ntag216MaxChineseChars in 288..294)

        // 48 Chinese characters = 144 UTF-8 bytes -> overflows NTAG213 (max 131B text), fits NTAG215 (max 488B text)
        val sampleChinese = "这是一段用于测试NFC留言贴纸芯片剩余容量与汉字可写数量精算引擎的标准中文样本数据测试完毕！"
        val expectedBytes = sampleChinese.toByteArray(Charsets.UTF_8).size
        val midSummary = NdefCapacityEstimator.estimatePlainTextCapacity(sampleChinese)
        assertEquals(expectedBytes, midSummary.currentTextUtf8Bytes)
        assertTrue("Sample text (${expectedBytes}B UTF-8) should overflow NTAG213", midSummary.ntag213RemainingTextBytes < 0)
        assertTrue("Sample text should fit NTAG215", midSummary.ntag215RemainingTextBytes > 300)

        val detectedSummary = NdefCapacityEstimator.estimatePlainTextCapacity(
            text = sampleChinese,
            detectedTagNameZh = "NTAG215",
            detectedTagUsableBytes = 504
        )
        assertEquals(504, detectedSummary.detectedTagUsableBytes)
        assertTrue((detectedSummary.detectedTagRemainingTextBytes ?: 0) > 300)
        assertTrue((detectedSummary.detectedTagRemainingChineseChars ?: 0) > 100)
    }

    @Test
    fun `builtin scheme rules convert singer and user homepages accurately`() {
        val engine = AppSchemeAndMusicEngine()
        val biliSpace = engine.parseShareLinkToScheme("来看看我的B站主页 https://space.bilibili.com/946974")
        assertNotNull(biliSpace)
        assertEquals("tv.danmaku.bili", biliSpace!!.matchedRule.packageName)
        assertEquals("bilibili://space/946974", biliSpace.generatedSchemeUri)

        val neteaseArtist = engine.parseShareLinkToScheme("分享歌手 https://music.163.com/#/artist?id=6452")
        assertNotNull(neteaseArtist)
        assertEquals("com.netease.cloudmusic", neteaseArtist!!.matchedRule.packageName)
        assertEquals("orpheus://artist/6452", neteaseArtist.generatedSchemeUri)
    }

    @Test
    fun `polymorphic kotlinx serialization of all NdefRecordModel variants including ExternalType succeeds without discriminator conflict`() {
        val json = kotlinx.serialization.json.Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        val allVariants: List<NdefRecordModel> = listOf(
            NdefRecordModel.PlainText("测试文本"),
            NdefRecordModel.Url("https://qr.alipay.com/fkx123"),
            NdefRecordModel.AppLaunch("com.eg.android.AlipayGphone", fallbackDownloadUrl = "https://www.alipay.com"),
            NdefRecordModel.ExternalType(domain = "xiaomi.com", type = "miconnect", payloadHexOrUtf8 = "4D49020101", isHex = true),
            NdefRecordModel.MimeMedia(mimeType = "application/vnd.wfa.wsc", payloadHexOrUtf8 = "100E", isHex = true),
            NdefRecordModel.Empty
        )

        val encoded = json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(NdefRecordModel.serializer()),
            allVariants
        )
        assertTrue(encoded.contains("\"externalType\""))

        val decoded = json.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(NdefRecordModel.serializer()),
            encoded
        )
        assertEquals(allVariants.size, decoded.size)
        val restoredExt = decoded[3] as NdefRecordModel.ExternalType
        assertEquals("xiaomi.com", restoredExt.domain)
        assertEquals("miconnect", restoredExt.type)
    }

    @Test
    fun `room AppDatabase_Impl schema metadata matches EmulationCardSlotEntity v4 columns and default values`() {
        val implSource = java.io.File("src/main/java/cn/nfctoolbox/data/AppDatabase_Impl.java").readText()
        assertTrue(implSource.contains("RoomOpenHelper.Delegate(4)"))
        assertTrue(implSource.contains("_columnsEmulationCardSlots.put(\"fullReportJson\", new TableInfo.Column(\"fullReportJson\", \"TEXT\", true, 0, \"''\", TableInfo.CREATED_FROM_ENTITY))"))
        assertTrue(implSource.contains("_columnsEmulationCardSlots.put(\"ndefRecordsJson\", new TableInfo.Column(\"ndefRecordsJson\", \"TEXT\", true, 0, \"''\", TableInfo.CREATED_FROM_ENTITY))"))
    }

    @Test
    fun `v132 AppSettings migratedLegibility upgrades legacy low contrast glass and wallpaper defaults`() {
        val legacySettings = cn.nfctoolbox.zeroui.data.AppSettings(
            glassIntensity = 62,
            glassBlurRadiusDp = 18f,
            glassTintAlpha = 0.22f,
            glassBorderAlpha = 0.24f,
            glassBackdropDimAlpha = 0.08f,
            wallpaperDimAlpha = 0.24f,
            wallpaperCardOpacity = 0.72f,
            extras = cn.nfctoolbox.zeroui.data.AppearanceExtras(
                topBar = cn.nfctoolbox.zeroui.data.TopBarStyle.Large
            ),
            v132LegibilityMigrated = false
        )
        val migrated = legacySettings.migratedLegibility()
        assertTrue(migrated.v132LegibilityMigrated)
        assertEquals(78, migrated.glassIntensity)
        assertEquals(26f, migrated.glassBlurRadiusDp, 0.001f)
        assertEquals(0.46f, migrated.glassTintAlpha, 0.001f)
        assertEquals(0.28f, migrated.glassBorderAlpha, 0.001f)
        assertEquals(0.16f, migrated.glassBackdropDimAlpha, 0.001f)
        assertEquals(0.32f, migrated.wallpaperDimAlpha, 0.001f)
        assertEquals(0.88f, migrated.wallpaperCardOpacity, 0.001f)
        assertEquals(cn.nfctoolbox.zeroui.data.TopBarStyle.Compact, migrated.extras.topBar)

        // Custom user values above floor remain untouched
        val customSettings = cn.nfctoolbox.zeroui.data.AppSettings(
            glassIntensity = 85,
            glassBlurRadiusDp = 30f,
            glassTintAlpha = 0.52f,
            wallpaperCardOpacity = 0.91f,
            v132LegibilityMigrated = false
        ).migratedLegibility()
        assertEquals(85, customSettings.glassIntensity)
        assertEquals(30f, customSettings.glassBlurRadiusDp, 0.001f)
        assertEquals(0.52f, customSettings.glassTintAlpha, 0.001f)
        assertEquals(0.91f, customSettings.wallpaperCardOpacity, 0.001f)
    }

    @Test
    fun `v132 WriteEcosystemCategory and CreativeWorkshopTools enforce concise labels and 8 grid entries`() {
        cn.nfctoolbox.domain.ndef.WriteEcosystemCategory.entries.forEach { category ->
            assertTrue(
                "Category title '${category.titleZh}' exceeds 8 chars",
                category.titleZh.length <= 8
            )
        }
        assertEquals(8, cn.nfctoolbox.presentation.ui.CreativeWorkshopTools.size)
        assertEquals(
            8,
            cn.nfctoolbox.presentation.ui.CreativeWorkshopTools.map { it.id }.toSet().size
        )
    }
}
