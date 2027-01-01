package cn.nfctoolbox

import cn.nfctoolbox.cardops.DeviceLoadAndConcurrencyGovernor
import cn.nfctoolbox.cardops.DumpAndKeyCodec
import cn.nfctoolbox.domain.DeviceLocationSnapshot
import cn.nfctoolbox.model.CustomMifareKeyConfig
import cn.nfctoolbox.model.MapVendor
import cn.nfctoolbox.model.MifareKeyAuthMode
import cn.nfctoolbox.model.NdefRecordModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V120FeaturesTest {

    @Test
    fun `batch key file parser extracts and deduplicates keys from keys dic csv json mct and flipper formats`() {
        val mixedFileContent = """
            # User personal key dictionary (.keys / .dic)
            A0A1A2A3A4A5
            0xB0B1B2B3B4B5 ; sector 1 key B
            11:22:33:44:55:66
            77-88-99-AA-BB-CC
            sector_2,a0a1a2a3a4a5,D3F7D3F7D3F7
            +Sector: 3
            00000000000000000000000000000000
            00000000000000000000000000000000
            00000000000000000000000000000000
            AABBCCDDEEFFFF078069CAFEBABE1234
        """.trimIndent()

        val jsonKeys = DumpAndKeyCodec.parseBatchKeyFileContent("""{"SectorKeys":{"0":{"KeyA":"1A2B3C4D5E6F"}}}""")
        assertTrue("Should extract JSON KeyA field", jsonKeys.contains("1A2B3C4D5E6F"))

        val extracted = DumpAndKeyCodec.parseBatchKeyFileContent(mixedFileContent)
        assertTrue("Should contain plain 12-hex key", extracted.contains("A0A1A2A3A4A5"))
        assertTrue("Should strip 0x prefix", extracted.contains("B0B1B2B3B4B5"))
        assertTrue("Should normalize colon-separated key", extracted.contains("112233445566"))
        assertTrue("Should normalize hyphen-separated key", extracted.contains("778899AABBCC"))
        assertTrue("Should extract CSV column key", extracted.contains("D3F7D3F7D3F7"))
        assertTrue("Should extract MCT trailer KeyA & KeyB", extracted.contains("AABBCCDDEEFF") && extracted.contains("CAFEBABE1234"))
        // Verify strict deduplication (A0A1A2A3A4A5 appeared twice)
        assertEquals(1, extracted.count { it == "A0A1A2A3A4A5" })
        // Verify 32-char data block of zeros wasn't misparsed as a 12-hex key
        assertFalse(extracted.contains("000000000000"))
    }

    @Test
    fun `parallel multi-thread key stream parser handles batch multi-format files accurately`() = runBlocking {
        val governor = DeviceLoadAndConcurrencyGovernor()
        val bulkLines = buildString {
            repeat(600) { idx ->
                appendLine("0x%012X # auto test key".format(0x100000000000L + idx))
            }
            // Intentional duplicates with different formatting
            appendLine("10:00:00:00:00:00")
            appendLine("10-00-00-00-00-01")
        }
        val keys = governor.parseUserKeyStreamParallel(bulkLines, context = null)
        assertEquals(600, keys.size)
        assertEquals("100000000000", keys.first())
    }

    @Test
    fun `custom sector key config resolves per-sector KeyA and KeyB overrides plus global defaults`() {
        val cfg = CustomMifareKeyConfig(
            defaultKeyAHex = "A1A2A3A4A5A6",
            defaultKeyBHex = "B1B2B3B4B5B6",
            perSectorRulesText = """
                # MAD sector 0 custom key
                0:A=A0A1A2A3A4A5,B=C0C1C2C3C4C5
                2-4:112233445566
            """.trimIndent(),
            fallbackToVaultOnMiss = false
        )

        val map = DumpAndKeyCodec.parseCustomSectorKeyMap(cfg, maxSectors = 16)
        assertEquals(16, map.size)

        // Sector 0 should prioritize its explicit KeyA and KeyB overrides before global defaults
        val sec0 = map[0]
        assertNotNull(sec0)
        assertEquals("A0A1A2A3A4A5", sec0!!.first.first())
        assertEquals("C0C1C2C3C4C5", sec0.second.first())

        // Sector 3 (in range 2-4) should prioritize 112233445566 for both A and B
        val sec3 = map[3]
        assertNotNull(sec3)
        assertEquals("112233445566", sec3!!.first.first())
        assertEquals("112233445566", sec3.second.first())

        // Sector 8 (no override) uses global default Key A & Key B
        val sec8 = map[8]
        assertNotNull(sec8)
        assertEquals(listOf("A1A2A3A4A5A6"), sec8!!.first)
        assertEquals(listOf("B1B2B3B4B5B6"), sec8.second)

        val flattened = DumpAndKeyCodec.flattenCustomKeys(cfg)
        assertTrue(flattened.containsAll(listOf("A0A1A2A3A4A5", "C0C1C2C3C4C5", "112233445566", "A1A2A3A4A5A6", "B1B2B3B4B5B6")))
    }

    @Test
    fun `dual MifareKeyAuthMode metadata and one-tap DeviceLocationSnapshot formatting work cleanly`() {
        assertEquals(2, MifareKeyAuthMode.entries.size)
        assertTrue(MifareKeyAuthMode.KEY_COLLISION_DICT.labelZh.contains("撞密钥"))
        assertTrue(MifareKeyAuthMode.CUSTOM_KNOWN_KEY.labelZh.contains("自定义密钥"))

        val snap = DeviceLocationSnapshot(
            latitude = 31.230416789,
            longitude = 121.473701234,
            accuracyMeters = 6.5f,
            providerName = "fused",
            resolvedPlaceLabel = "上海市黄浦区人民大道"
        )
        assertEquals("31.230417", snap.formattedLat)
        assertEquals("121.473701", snap.formattedLon)

        val geoRecord = NdefRecordModel.GeoLocation(
            latitude = snap.latitude,
            longitude = snap.longitude,
            label = snap.resolvedPlaceLabel
        )
        assertTrue(geoRecord.summaryZh.contains("31.230417") || geoRecord.summaryZh.contains("31.2304"))

        val navRecord = NdefRecordModel.MapNavigation(
            destinationName = snap.resolvedPlaceLabel,
            latitude = snap.latitude,
            longitude = snap.longitude,
            mapVendor = MapVendor.AMAP
        )
        assertTrue(navRecord.summaryZh.contains("高德"))
    }
}
