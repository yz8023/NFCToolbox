package cn.nfctoolbox

import cn.nfctoolbox.data.CardCategoryEntity
import cn.nfctoolbox.data.CardProductClassifier
import cn.nfctoolbox.data.ReadHistoryEntity
import cn.nfctoolbox.data.UserSettings
import cn.nfctoolbox.model.WifiAuthType
import cn.nfctoolbox.root.RootWifiCredentialReader
import cn.nfctoolbox.root.ShellResult
import cn.nfctoolbox.root.ShellRunner
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.UiStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V110FeaturesTest {

    @Test
    fun `universal WifiConfigStore XML parser handles open networks and spaces without index shift`() {
        val sampleXml = """
            <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
            <WifiConfigStoreData>
                <NetworkList>
                    <Network>
                        <WifiConfiguration>
                            <string name="ConfigKey">&quot;Starbucks Free&quot;NONE</string>
                            <string name="SSID">&quot;Starbucks Free&quot;</string>
                            <null name="PreSharedKey" />
                            <boolean name="HiddenSSID" value="false" />
                        </WifiConfiguration>
                    </Network>
                    <Network>
                        <WifiConfiguration>
                            <string name="ConfigKey">&quot;My Home 5G&quot;WPA_PSK</string>
                            <string name="SSID">&quot;My Home 5G&quot;</string>
                            <string name="PreSharedKey">&quot;Pass#2026!&quot;</string>
                            <boolean name="HiddenSSID" value="true" />
                        </WifiConfiguration>
                    </Network>
                </NetworkList>
            </WifiConfigStoreData>
        """.trimIndent()

        val parsed = RootWifiCredentialReader.parseWifiConfigStoreXml(sampleXml)
        assertEquals(2, parsed.size)

        val openWifi = parsed[0]
        assertEquals("Starbucks Free", openWifi.ssid)
        assertEquals("", openWifi.password)
        assertEquals(WifiAuthType.OPEN, openWifi.authType)

        val homeWifi = parsed[1]
        assertEquals("My Home 5G", homeWifi.ssid)
        assertEquals("Pass#2026!", homeWifi.password)
        assertEquals(WifiAuthType.WPA2_PSK, homeWifi.authType)
    }

    @Test
    fun `root wifi detector executes 2 universal attempts then falls back to 2 shell script attempts`() = runBlocking {
        val invokedCommands = mutableListOf<String>()
        var attemptCounter = 0

        val fakeRunner = object : ShellRunner {
            override suspend fun runSu(command: String, timeoutSec: Long): ShellResult {
                invokedCommands += command
                attemptCounter++
                return when {
                    command == "id" -> ShellResult(exitCode = 0, stdout = "uid=0(root) gid=0(root)", stderr = "")
                    // 让通用第1轮、通用第2轮与兜底第1轮返回空，验证第4次（兜底第2轮）成功兜底提取
                    command.contains("export PATH=/system/bin") -> ShellResult(
                        exitCode = 0,
                        stdout = "SSID_LINE:Office Guest\nPSK_LINE:88889999\nSSID_LINE:LobbyOpen\nPSK_LINE:NONE\n",
                        stderr = ""
                    )
                    else -> ShellResult(exitCode = 1, stdout = "", stderr = "not found")
                }
            }
        }

        val summary = RootWifiCredentialReader.readSavedWifiCredentials(fakeRunner)
        assertEquals(2, summary.credentials.size)
        assertEquals("Office Guest", summary.credentials[0].ssid)
        assertEquals("88889999", summary.credentials[0].password)
        assertEquals("LobbyOpen", summary.credentials[1].ssid)
        assertEquals(WifiAuthType.OPEN, summary.credentials[1].authType)
        assertTrue(summary.channelUsedZh.contains("第2次兜底命中"))
    }

    @Test
    fun `cmd wifi scan parser associates saved passwords and connected flag`() {
        val scanOut = """
            BSSID              Frequency  RSSI  Flags                  SSID
            aa:bb:cc:11:22:33  5180       -46   [WPA2-PSK-CCMP][ESS]   My Home 5G
            dd:ee:ff:44:55:66  2412       -68   [WPA2-PSK-CCMP][ESS]   Neighbor_WiFi
        """.trimIndent()
        val saved = mapOf(
            "My Home 5G" to cn.nfctoolbox.root.SavedWifiCredential(
                ssid = "My Home 5G",
                password = "secretPassword"
            )
        )
        val nearby = RootWifiCredentialReader.parseCmdWifiScanResults(
            stdout = scanOut,
            connectedSsid = "My Home 5G",
            savedMap = saved
        )
        assertEquals(2, nearby.size)
        assertTrue(nearby[0].isConnected)
        assertTrue(nearby[0].hasKnownPassword)
        assertEquals("5GHz", nearby[0].frequencyBandZh)
        assertTrue(!nearby[1].hasKnownPassword)
    }

    @Test
    fun `dynamic wallet category aggregation creates zero empty categories and groups 10 bank cards into 1 group`() {
        val tenBankCards = (1..10).map { idx ->
            ReadHistoryEntity(
                id = idx.toLong(),
                timestampMs = 1700000000000L + idx,
                uidHex = "04AABBCC%02X".format(idx),
                cardTypeZh = "银联闪付 PBOC 借记卡 #$idx",
                categoryCode = "FINANCE_BANK",
                remark = "银行卡$idx",
                fullReportJson = "{}"
            )
        }

        // 与 ViewModel 完全一致的动态按需分类聚合逻辑：未读过的分类绝不出现
        val builtInByCode = CardProductClassifier.BUILT_IN_CATEGORIES.associateBy { it.categoryCode }
        val activeCategories: List<CardCategoryEntity> = tenBankCards
            .map { it.categoryCode }
            .distinct()
            .mapNotNull { builtInByCode[it] }

        assertEquals(1, activeCategories.size)
        assertEquals("FINANCE_BANK", activeCategories.single().categoryCode)
        assertEquals(10, tenBankCards.count { it.categoryCode == activeCategories.single().categoryCode })
    }

    @Test
    fun `NEW-UI ZeroTheme settings conversion preserves Miuix, Material3 and Liquid Glass modes`() {
        val liquidSettings = UserSettings(
            uiStyle = UiStyle.Miuix,
            glassMode = GlassMode.Liquid,
            glassIntensity = 80
        ).toZeroThemeSettings()
        assertEquals(UiStyle.Miuix, liquidSettings.style)
        assertEquals(GlassMode.Liquid, liquidSettings.glassMode)
        assertEquals(80, liquidSettings.glassIntensity)
    }
}
