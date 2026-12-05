package cn.nfctoolbox.protocol

import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.model.TagFamily
import cn.nfctoolbox.model.TransitCardInfo
import cn.nfctoolbox.model.TransitGateRecord
import cn.nfctoolbox.model.TransitTransactionRecord
import cn.nfctoolbox.nfc.IsoDepPort
import cn.nfctoolbox.nfc.NfcFPort
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 对标 NFSee / Metrodroid / farebot：
 * 全维度只读解析全国交通一卡通 (T-Union)、深圳通、岭南通、上海公交卡、北京一卡通、银联/EMV 闪付及 Sony FeliCa (八达通/Suica/ICOCA 系)
 * 完整提取：余额、卡号、闸机进出站记录 (0x17/0x1E)、交易时间明细 (0x18)、城市编码、起止有效期、运营商、发行商、IDm/PMm、AID！
 * 严格遵循纯只读原则，并提供写卡防误操作拦截守卫 (`TransitWriteSafetyGuard`)。
 */
object TransitAndFinanceCardReader {

    const val HIGH_RISK_WARNING_ZH =
        "【高危安全警告】交通卡、储值卡与金融卡受硬件密钥与国家法规保护，本工具仅做 100% 纯只读解析，已底层拦截一切写卡修改操作！严禁使用任何外部设备强行篡改扇区或金额数据，否则将导致卡片永久锁死报废或触发风控追责，后果自负！"

    /** 交通运输部《全国交通一卡通互联互通》发卡城市代码与当地运营公司映射表 */
    private data class CityMeta(val cityZh: String, val operatorZh: String)

    private val T_UNION_CITY_META = mapOf(
        "1000" to CityMeta("北京", "北京市政交通一卡通有限公司"),
        "1200" to CityMeta("天津", "天津城市一卡通有限公司"),
        "1300" to CityMeta("石家庄", "石家庄一卡通科技有限公司"),
        "1320" to CityMeta("唐山", "唐山市公交一卡通"),
        "1340" to CityMeta("秦皇岛", "秦皇岛一卡通"),
        "1610" to CityMeta("太原", "太原市公共交通控股集团"),
        "1910" to CityMeta("呼和浩特", "呼和浩特市城发一卡通"),
        "2100" to CityMeta("沈阳", "沈阳盛京通有限公司"),
        "2210" to CityMeta("大连", "大连明珠公用卡股份有限公司"),
        "2410" to CityMeta("长春", "长春轨道交通集团"),
        "2610" to CityMeta("哈尔滨", "哈尔滨城市通智能卡公司"),
        "2000" to CityMeta("上海", "上海久事公共交通卡开发有限公司"),
        "3100" to CityMeta("南京 (江苏交通一卡通)", "江苏交通一卡通有限公司"),
        "3120" to CityMeta("无锡", "无锡市民卡有限公司"),
        "3130" to CityMeta("常州", "常州市民卡有限公司"),
        "3140" to CityMeta("徐州", "徐州淮海通市民卡"),
        "3150" to CityMeta("苏州", "苏州市市民卡有限公司"),
        "3160" to CityMeta("南通", "南通市民卡有限公司"),
        "3300" to CityMeta("杭州", "杭州市民卡有限公司"),
        "3310" to CityMeta("宁波", "宁波市民卡运营管理有限公司"),
        "3330" to CityMeta("温州", "温州市民卡服务有限公司"),
        "3350" to CityMeta("嘉兴", "嘉兴市民卡有限公司"),
        "3610" to CityMeta("合肥", "合肥城市通卡股份有限公司"),
        "3900" to CityMeta("福州", "福州榕城一卡通有限公司"),
        "3910" to CityMeta("厦门", "厦门易通卡运营有限责任公司"),
        "4210" to CityMeta("南昌", "南昌洪城一卡通投资有限公司"),
        "4500" to CityMeta("济南", "济南公共交通集团泉城通"),
        "4510" to CityMeta("青岛", "青岛琴岛通卡股份有限公司"),
        "4520" to CityMeta("淄博", "淄博齐达通"),
        "4550" to CityMeta("烟台", "烟台市民卡"),
        "4910" to CityMeta("郑州", "郑州城市一卡通 (绿城通)"),
        "5210" to CityMeta("武汉", "武汉城市一卡通有限公司 (武汉通)"),
        "5510" to CityMeta("长沙", "长沙潇湘一卡通"),
        "5100" to CityMeta("广州 (岭南通)", "广东岭南通股份有限公司 / 广州羊城通"),
        "5180" to CityMeta("深圳", "深圳市深圳通有限公司"),
        "5190" to CityMeta("珠海", "珠海通科技有限公司"),
        "5200" to CityMeta("佛山", "佛山市广佛通电子收费运营有限公司"),
        "5230" to CityMeta("东莞", "东莞通股份有限公司"),
        "5280" to CityMeta("中山", "中山通智能卡有限公司"),
        "5710" to CityMeta("南宁", "南宁轨道交通邕桂通"),
        "5910" to CityMeta("海口", "海南一卡通"),
        "4000" to CityMeta("重庆", "重庆城市通卡支付有限责任公司 (宜居畅通卡)"),
        "6100" to CityMeta("成都", "成都天府通金融服务股份有限公司"),
        "6510" to CityMeta("贵阳", "贵阳移动金融一卡通"),
        "6710" to CityMeta("昆明", "昆明智慧通"),
        "7100" to CityMeta("西安", "西安城市一卡通有限责任公司 (长安通)"),
        "7310" to CityMeta("兰州", "兰州公交集团金城通"),
        "7510" to CityMeta("西宁", "西宁夏都通"),
        "7610" to CityMeta("银川", "银川兴庆通"),
        "8300" to CityMeta("乌鲁木齐", "乌鲁木齐红山一卡通"),
        "8520" to CityMeta("香港", "香港互联互通交通卡"),
        "8530" to CityMeta("澳门", "澳门通股份有限公司")
    )

    private data class TransitAppSpec(
        val aidHex: String,
        val brandZh: String,
        val defaultCityZh: String,
        val defaultCityCode: String,
        val issuerZh: String,
        val defaultOperatorZh: String,
        val isPbocUpay: Boolean = false
    )

    private val SUPPORTED_SPECS = listOf(
        TransitAppSpec(
            aidHex = "A000000632010105",
            brandZh = "全国交通一卡通 (交通联合 T-Union)",
            defaultCityZh = "全国互联互通",
            defaultCityCode = "0000",
            issuerZh = "中华人民共和国交通运输部互联互通清分结算中心 (China T-Union)",
            defaultOperatorZh = "全国交通一卡通成员发卡机构"
        ),
        TransitAppSpec(
            aidHex = "535A542E57414C4C45542E454E56",
            brandZh = "深圳通 (Shenzhen Tong)",
            defaultCityZh = "深圳",
            defaultCityCode = "5180",
            issuerZh = "住建部城市一卡通 / 深圳通标准",
            defaultOperatorZh = "深圳市深圳通有限公司"
        ),
        TransitAppSpec(
            aidHex = "5943542E55534552",
            brandZh = "岭南通 · 羊城通 (Lingnan Pass)",
            defaultCityZh = "广州/广东省",
            defaultCityCode = "5100",
            issuerZh = "广东省交通运输厅岭南通标准",
            defaultOperatorZh = "广东岭南通股份有限公司 / 广州羊城通有限公司"
        ),
        TransitAppSpec(
            aidHex = "A00000000386980701",
            brandZh = "上海公共交通卡 / 住建部城市一卡通",
            defaultCityZh = "上海",
            defaultCityCode = "2000",
            issuerZh = "住建部全国城市一卡通互联互通 (City Union)",
            defaultOperatorZh = "上海久事公共交通卡开发有限公司"
        ),
        TransitAppSpec(
            aidHex = "9156000014010001",
            brandZh = "北京市政交通一卡通",
            defaultCityZh = "北京",
            defaultCityCode = "1000",
            issuerZh = "北京市交通委员会一卡通标准",
            defaultOperatorZh = "北京市政交通一卡通有限公司"
        ),
        TransitAppSpec(
            aidHex = "A000000333010101",
            brandZh = "银联闪付借记卡",
            defaultCityZh = "中国银联",
            defaultCityCode = "0156",
            issuerZh = "中国银联股份有限公司 (UnionPay)",
            defaultOperatorZh = "银联成员商业银行",
            isPbocUpay = true
        ),
        TransitAppSpec(
            aidHex = "A000000333010102",
            brandZh = "银联闪付贷记卡",
            defaultCityZh = "中国银联",
            defaultCityCode = "0156",
            issuerZh = "中国银联股份有限公司 (UnionPay)",
            defaultOperatorZh = "银联成员商业银行",
            isPbocUpay = true
        )
    )

    /** 综合只读探测入口（同时支持 ISO-DEP CPU 卡与 Sony FeliCa 八达通/Suica 系交通卡） */
    fun readTransitOrFinanceCard(isoDep: IsoDepPort?, nfcF: NfcFPort? = null, uidFallback: ByteArray? = null): TransitCardInfo? {
        if (isoDep != null) {
            val isoResult = runCatching {
                isoDep.useConnected { port ->
                    for (spec in SUPPORTED_SPECS.filterNot { it.isPbocUpay }) {
                        val aid = spec.aidHex.hexToByteArray()
                        val selectCmd = byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aid.size.toByte()) + aid + byteArrayOf(0x00)
                        val selResp = runCatching { port.transceive(selectCmd) }.getOrNull() ?: continue
                        if (!isSw9000(selResp)) continue
                        return@useConnected parseStandardChinaTransit(port, spec)
                    }
                    EmvBankCardInspector.readEmvOrPbocCard(port)
                }
            }.getOrNull()
            if (isoResult != null) return isoResult
        }
        if (nfcF != null) {
            return readFelicaTransitCard(nfcF, uidFallback)
        }
        return null
    }

    private fun parseStandardChinaTransit(port: IsoDepPort, spec: TransitAppSpec): TransitCardInfo {
        // 1. 读取 0x15 公共应用基本信息文件 (00 B0 95 00 1E) -> 提取城市代码、运营商、卡号、起止有效期
        val file15 = runCatching { port.transceive("00B095001E".hexToByteArray()) }.getOrNull()
        var cityCode = spec.defaultCityCode
        var cityZh = spec.defaultCityZh
        var operatorZh = spec.defaultOperatorZh
        var cardNo = ""
        var issueDate = ""
        var expiryDate = ""

        if (file15 != null && isSw9000(file15) && file15.size >= 30) {
            val payload = file15.copyOfRange(0, file15.size - 2)
            val hex = payload.toHexString()
            val extractedCode = hex.substring(4, 8)
            if (extractedCode != "0000") cityCode = extractedCode
            T_UNION_CITY_META[cityCode]?.let { meta ->
                cityZh = "${meta.cityZh} ($cityCode)"
                operatorZh = meta.operatorZh
            }
            cardNo = hex.substring(20, 40).trimStart('0').ifEmpty { hex.substring(20, 40) }
            issueDate = formatBcdDate(hex.substring(40, 48))
            expiryDate = formatBcdDate(hex.substring(48, 56))
        }

        // 2. 读取电子钱包余额 (80 5C 00 02 04)
        val balResp = runCatching { port.transceive("805C000204".hexToByteArray()) }.getOrNull()
        val balanceCents = if (balResp != null && isSw9000(balResp) && balResp.size >= 6) {
            ByteBuffer.wrap(balResp, 0, 4).int
        } else 0

        // 3. 读取 0x17 / 0x1E 轨道交通/公交复合应用闸机进出站记录文件
        val gateList = mutableListOf<TransitGateRecord>()
        for (sfiP2 in listOf(0xB8.toByte(), 0xBC.toByte(), 0xF4.toByte())) { // SFI 0x17 循环/变长记录 & SFI 0x1E 地铁进出站文件
            for (recNo in 1..4) {
                val gResp = runCatching { port.transceive(byteArrayOf(0x00, 0xB2.toByte(), recNo.toByte(), sfiP2, 0x00)) }.getOrNull()
                if (gResp == null || !isSw9000(gResp) || gResp.size < 18) break
                val gBody = gResp.copyOfRange(0, gResp.size - 2)
                if (gBody.all { it == 0.toByte() || it == 0xFF.toByte() }) continue

                val statusByte = gBody[0].toInt() and 0xFF
                val statusZh = when (statusByte) {
                    0x01, 0x11 -> "进站闸机刷卡 (已进站待出站)"
                    0x02, 0x12 -> "出站闸机扣费完成 (正常出站)"
                    0x03 -> "公交车载刷卡机"
                    else -> "闸机/复合状态 (0x${"%02X".format(statusByte)})"
                }
                val lineHex = gBody.copyOfRange(1, 3).toHexString()
                val stationGateHex = gBody.copyOfRange(3, 9.coerceAtMost(gBody.size)).toHexString()
                val timeCandidate = gBody.toHexString().let { full ->
                    Regex("20[2-3][0-9](0[1-9]|1[0-2])([0-2][0-9]|3[01])([01][0-9]|2[0-3])[0-5][0-9][0-5][0-9]")
                        .find(full)?.value.orEmpty()
                }
                gateList += TransitGateRecord(
                    recordIndex = gateList.size + 1,
                    gateStatusZh = statusZh,
                    stationOrGateHex = stationGateHex,
                    lineOrOperatorCodeHex = lineHex,
                    timestampFormatted = if (timeCandidate.isNotEmpty()) formatBcdDateTime(timeCandidate) else "未知时间"
                )
            }
            if (gateList.isNotEmpty()) break
        }

        // 4. 读取 0x18 交易明细循环记录文件前 10 笔 (00 B2 <recNo> C4 17)
        val txList = mutableListOf<TransitTransactionRecord>()
        for (recNo in 1..10) {
            val cmd = byteArrayOf(0x00, 0xB2.toByte(), recNo.toByte(), 0xC4.toByte(), 0x17)
            val resp = runCatching { port.transceive(cmd) }.getOrNull() ?: break
            if (!isSw9000(resp) || resp.size < 25) break
            val rec = resp.copyOfRange(0, 23)
            if (rec.all { it == 0.toByte() || it == 0xFF.toByte() }) continue

            val seq = ((rec[0].toInt() and 0xFF) shl 8) or (rec[1].toInt() and 0xFF)
            val amount = ByteBuffer.wrap(rec, 5, 4).int
            if (amount == 0 && seq == 0) continue
            val txType = when (rec[9].toInt() and 0xFF) {
                0x01, 0x02 -> "圈存/充值"
                0x05, 0x06, 0x09 -> "乘车/闸机扣费"
                else -> "复合交易(0x${"%02X".format(rec[9])})"
            }
            val terminalHex = rec.copyOfRange(10, 16).toHexString()
            val timeRaw = rec.copyOfRange(16, 23).toHexString()
            val sign = if (txType.contains("充值")) "+" else "-"
            txList += TransitTransactionRecord(
                seqNumber = seq,
                amountCents = amount,
                amountYuanText = "$sign${formatYuan(amount)}",
                txTypeZh = txType,
                timestampFormatted = formatBcdDateTime(timeRaw),
                terminalIdHex = terminalHex
            )
        }

        return TransitCardInfo(
            cardBrandZh = spec.brandZh,
            cityNameZh = cityZh,
            cityCodeHex = cityCode,
            issuerNameZh = spec.issuerZh,
            operatorNameZh = operatorZh,
            aidHex = spec.aidHex,
            cardNumber = cardNo,
            balanceCents = balanceCents,
            balanceYuanFormatted = "¥${formatYuan(balanceCents)}",
            issueDate = issueDate,
            expiryDate = expiryDate,
            gateRecords = gateList,
            recentTransactions = txList,
            highRiskWarningZh = HIGH_RISK_WARNING_ZH
        )
    }

    /** Sony FeliCa (JIS X 6319-4) 交通储值卡解析（提取 8 字节 IDm、PMm、系统代码、发行商及 0x090F 闸机历史记录） */
    private fun readFelicaTransitCard(nfcF: NfcFPort, uidFallback: ByteArray?): TransitCardInfo? = runCatching {
        nfcF.useConnected { port ->
            val pollResp = runCatching {
                port.transceive(byteArrayOf(0x06, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0x01, 0x0F))
            }.getOrNull()

            val idmBytes = when {
                pollResp != null && pollResp.size >= 10 -> pollResp.copyOfRange(2, 10)
                uidFallback != null && uidFallback.size == 8 -> uidFallback
                else -> return@useConnected null
            }
            val pmmBytes = if (pollResp != null && pollResp.size >= 18) pollResp.copyOfRange(10, 18) else (port.manufacturer ?: ByteArray(8))
            val sysCodeHex = if (pollResp != null && pollResp.size >= 20) pollResp.copyOfRange(18, 20).toHexString()
            else (port.systemCode?.toHexString() ?: "FFFF")

            val (brandZh, cityZh, operatorZh) = when (sysCodeHex.uppercase()) {
                "8008" -> Triple("香港八达通 (Octopus FeliCa)", "中国香港 (852)", "八达通卡有限公司 (Octopus Cards Ltd)")
                "0003" -> Triple("日本交通系 IC 卡 (Suica / PASMO / ICOCA)", "日本全国互通", "JR东日本 / 交通系 IC 协议会")
                "80DE" -> Triple("深圳通早期 FeliCa 卡", "深圳", "深圳市深圳通有限公司")
                else -> Triple("Sony FeliCa 智能交通/电子货币卡", "SystemCode=0x$sysCodeHex", "Sony FeliCa 授权运营商")
            }

            // 尝试读取日本交通系公开历史服务块 0x090F (Little Endian: 0F 09) 提取余额与闸机记录
            var latestBalance = 0
            val txList = mutableListOf<TransitTransactionRecord>()
            val felicaGateList = mutableListOf<TransitGateRecord>()
            runCatching {
                val body = ByteArrayOutputStream().apply {
                    write(0x06)
                    write(idmBytes)
                    write(0x01)
                    write(0x0F); write(0x09) // Service 0x090F
                    write(0x04)
                    for (b in 0..3) { write(0x80); write(b) }
                }.toByteArray()
                val rdResp = port.transceive(byteArrayOf((body.size + 1).toByte()) + body)
                if (rdResp.size >= 29 && rdResp[10].toInt() == 0 && rdResp[11].toInt() == 0) {
                    val count = rdResp[12].toInt() and 0xFF
                    for (i in 0 until count) {
                        val off = 13 + i * 16
                        if (off + 16 > rdResp.size) break
                        val blk = rdResp.copyOfRange(off, off + 16)
                        val bal = ByteBuffer.wrap(blk, 10, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                        if (i == 0) latestBalance = bal
                        val rawDate = ((blk[4].toInt() and 0xFF) shl 8) or (blk[5].toInt() and 0xFF)
                        val yy = (rawDate ushr 9) and 0x7F
                        val mm = (rawDate ushr 5) and 0x0F
                        val dd = rawDate and 0x1F
                        val dateStr = if (mm in 1..12 && dd in 1..31) "20%02d-%02d-%02d".format(yy, mm, dd) else "FeliCa 记录 #${i + 1}"
                        val inStation = blk.copyOfRange(6, 8).toHexString()
                        val outStation = blk.copyOfRange(8, 10).toHexString()
                        felicaGateList += TransitGateRecord(
                            recordIndex = i + 1,
                            gateStatusZh = "闸机进站[$inStation]->出站[$outStation]",
                            stationOrGateHex = outStation,
                            lineOrOperatorCodeHex = inStation,
                            timestampFormatted = dateStr
                        )
                        txList += TransitTransactionRecord(
                            seqNumber = i + 1,
                            amountCents = bal,
                            amountYuanText = "余额 $bal (日元/港币单位)",
                            txTypeZh = "闸机进站[$inStation]->出站[$outStation]",
                            timestampFormatted = dateStr,
                            terminalIdHex = "$inStation-$outStation"
                        )
                    }
                }
            }

            TransitCardInfo(
                cardBrandZh = brandZh,
                cityNameZh = cityZh,
                cityCodeHex = sysCodeHex,
                issuerNameZh = "Sony FeliCa 技术标准发行方",
                operatorNameZh = operatorZh,
                aidHex = "FELICA_SYS_$sysCodeHex",
                idmHex = idmBytes.toHexString(),
                pmmHex = pmmBytes.toHexString(),
                cardNumber = "IDm: ${idmBytes.toHexString(" ")}",
                balanceCents = latestBalance,
                balanceYuanFormatted = if (latestBalance > 0) "¥$latestBalance (JPY)" else "需联机或加密服务查询",
                gateRecords = felicaGateList,
                recentTransactions = txList,
                highRiskWarningZh = HIGH_RISK_WARNING_ZH
            )
        }
    }.getOrNull()

    private fun isSw9000(resp: ByteArray): Boolean =
        resp.size >= 2 && (resp[resp.size - 2].toInt() and 0xFF) == 0x90 && (resp[resp.size - 1].toInt() and 0xFF) == 0x00

    private fun formatYuan(cents: Int): String = "%.2f".format(cents / 100.0)

    private fun formatBcdDate(bcd8: String): String =
        if (bcd8.length == 8 && bcd8.all { it.isDigit() } && !bcd8.startsWith("0000"))
            "${bcd8.substring(0, 4)}-${bcd8.substring(4, 6)}-${bcd8.substring(6, 8)}"
        else ""

    private fun formatBcdDateTime(bcd14: String): String =
        if (bcd14.length >= 14 && bcd14.take(14).all { it.isDigit() })
            "${bcd14.substring(0, 4)}-${bcd14.substring(4, 6)}-${bcd14.substring(6, 8)} ${bcd14.substring(8, 10)}:${bcd14.substring(10, 12)}:${bcd14.substring(12, 14)}"
        else bcd14
}

/**
 * 交通卡 / 银行卡防误刷提示守卫：
 * 默认保护日常用户免于误触刷坏交通卡/银行卡；若用户在设置中主动开启 `unrestrictedExpertMode = true`（比如调试自有 SAK=0x28 复合卡），
 * 遵循「可提示不参与，但绝不封锁底层通道」原则直接放行。
 */
object TransitWriteSafetyGuard {
    @Volatile
    var globalUnrestrictedExpertMode: Boolean = false

    fun ensureNotProtectedTransitOrBankCard(tag: TagHandle, unrestrictedMode: Boolean = globalUnrestrictedExpertMode) {
        if (unrestrictedMode) return
        val ident = AtqaSakAndUidAnalyzer.identifyCard(
            tag.uid,
            tag.techNames,
            tag.nfcA()?.atqa,
            tag.nfcA()?.sak,
            tag.isoDep()?.historicalBytes,
            tag.mifareUltralight(),
            tag.isoDep()
        )
        require(ident.family !in setOf(TagFamily.CHINA_TRANSIT_CPU, TagFamily.CHINA_BANK_UPAY)) {
            TransitAndFinanceCardReader.HIGH_RISK_WARNING_ZH
        }
        if (tag.isoDep() != null || tag.nfcF() != null) {
            val probed = TransitAndFinanceCardReader.readTransitOrFinanceCard(tag.isoDep(), tag.nfcF(), tag.uid)
            require(probed == null) { TransitAndFinanceCardReader.HIGH_RISK_WARNING_ZH }
        }
    }
}
