package cn.nfctoolbox.protocol

import cn.nfctoolbox.core.HexUtils
import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.core.HexUtils.toHexString
import cn.nfctoolbox.nfc.TagHandle
import cn.nfctoolbox.nfc.useConnected
import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class Ntag424SdmVerifyResult(
    val uid7Hex: String,
    val readCounter: Int,
    val cmacValid: Boolean,
    val expectedCmac8Hex: String,
    val providedCmac8Hex: String,
    val summaryZh: String
)

/**
 * 高阶金融/防伪密码学协议引擎：
 * 1) RFC 4493 标准 AES-128-CMAC 算法实现
 * 2) NXP NTAG 424 DNA (AN12196) SUN / SDM 动态加密防伪 URL 解密与 CMAC 离线真伪校验器
 * 3) MIFARE Ultralight C (MF0ICU2) 双倍长 2-Key 3DES (0x1A 双向挑战应答) 硬件认证引擎
 */
object Ntag424SdmAndUltralightCCrypto {

    // ==================== 1. RFC 4493 标准 AES-128-CMAC ====================

    fun computeAes128Cmac(key16: ByteArray, message: ByteArray): ByteArray {
        require(key16.size == 16) { "AES-128 密钥长度必须为 16 字节" }
        val ecb = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key16, "AES"))
        }
        val zeroBlock = ByteArray(16)
        val l = ecb.doFinal(zeroBlock)
        val k1 = shiftLeftWithRb(l)
        val k2 = shiftLeftWithRb(k1)

        val n = if (message.isEmpty()) 1 else (message.size + 15) / 16
        val completeLastBlock = message.isNotEmpty() && (message.size % 16 == 0)

        val mLast = ByteArray(16)
        if (completeLastBlock) {
            val lastStart = (n - 1) * 16
            for (i in 0 until 16) {
                mLast[i] = (message[lastStart + i].toInt() xor k1[i].toInt()).toByte()
            }
        } else {
            val rem = if (message.isEmpty()) 0 else message.size % 16
            val lastStart = (n - 1) * 16
            val padded = ByteArray(16)
            if (rem > 0) System.arraycopy(message, lastStart, padded, 0, rem)
            padded[rem] = 0x80.toByte()
            for (i in 0 until 16) {
                mLast[i] = (padded[i].toInt() xor k2[i].toInt()).toByte()
            }
        }

        var x = ByteArray(16)
        val y = ByteArray(16)
        for (blk in 0 until n - 1) {
            val off = blk * 16
            for (i in 0 until 16) y[i] = (x[i].toInt() xor message[off + i].toInt()).toByte()
            x = ecb.doFinal(y)
        }
        for (i in 0 until 16) y[i] = (x[i].toInt() xor mLast[i].toInt()).toByte()
        return ecb.doFinal(y)
    }

    private fun shiftLeftWithRb(block16: ByteArray): ByteArray {
        val out = ByteArray(16)
        var carry = 0
        for (i in 15 downTo 0) {
            val v = block16[i].toInt() and 0xFF
            out[i] = ((v shl 1) or carry).toByte()
            carry = (v ushr 7) and 0x01
        }
        if ((block16[0].toInt() and 0x80) != 0) {
            out[15] = (out[15].toInt() xor 0x87).toByte()
        }
        return out
    }

    // ==================== 2. NTAG 424 DNA SDM / SUN (AN12196) 加密生成与离线验真 ====================

    /**
     * 生成标准 NTAG 424 DNA SUN 动态防伪参数 (picc_data 32Hex + cmac 16Hex)：
     * - PICCData 明文 (16B): [Tag=0xC7][UID(7B)][ReadCounter(3B LE)][RandomPadding(5B)] -> 使用 MetaReadKey 做 AES-128-CBC (IV=0) 加密
     * - Session FileRead MAC Key 派生: SV2 = 3C C3 00 01 00 80 || UID(7B) || ReadCounter(3B LE) -> Ks = CMAC(SdmFileReadKey, SV2)
     * - Truncated SDMMAC (8B): 对 CMAC(Ks, dynamicInputAscii) 取奇数下标字节 [1, 3, 5, 7, 9, 11, 13, 15]（NXP AN12196 标准截断规则！）
     */
    fun generateNtag424SunParameters(
        uid7Bytes: ByteArray,
        readCounter24Bit: Int,
        sdmMetaReadKey16: ByteArray,
        sdmFileReadKey16: ByteArray = sdmMetaReadKey16,
        macInputAsciiBytes: ByteArray = ByteArray(0)
    ): Pair<String, String> {
        require(uid7Bytes.size == 7 && sdmMetaReadKey16.size == 16 && sdmFileReadKey16.size == 16)
        val ctrLe3 = byteArrayOf(
            (readCounter24Bit and 0xFF).toByte(),
            ((readCounter24Bit ushr 8) and 0xFF).toByte(),
            ((readCounter24Bit ushr 16) and 0xFF).toByte()
        )
        val plainPicc = ByteArray(16)
        plainPicc[0] = 0xC7.toByte() // Bit7=UID mirrored, Bit6=ReadCtr mirrored, Len=7
        System.arraycopy(uid7Bytes, 0, plainPicc, 1, 7)
        System.arraycopy(ctrLe3, 0, plainPicc, 8, 3)

        val cbcEnc = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(sdmMetaReadKey16, "AES"), IvParameterSpec(ByteArray(16)))
        }
        val encPiccHex = cbcEnc.doFinal(plainPicc).toHexString()

        val sv2 = "3CC300010080".hexToByteArray() + uid7Bytes + ctrLe3
        val sessionMacKey = computeAes128Cmac(sdmFileReadKey16, sv2)
        val fullMac16 = computeAes128Cmac(sessionMacKey, macInputAsciiBytes)
        val truncated8 = ByteArray(8) { idx -> fullMac16[idx * 2 + 1] }
        return encPiccHex to truncated8.toHexString()
    }

    /** 离线解密并验证 NTAG 424 DNA 动态防伪标签刷出的 `picc_data` 与 `cmac` */
    fun verifyNtag424SunParameters(
        encryptedPiccData32Hex: String,
        providedCmac16Hex: String,
        sdmMetaReadKeyHex: String,
        sdmFileReadKeyHex: String = sdmMetaReadKeyHex,
        macInputAsciiBytes: ByteArray = ByteArray(0)
    ): Result<Ntag424SdmVerifyResult> = runCatching {
        require(HexUtils.isValidHex(encryptedPiccData32Hex, 16)) { "PICCData 必须为 16 字节 (32位 Hex)" }
        require(HexUtils.isValidHex(providedCmac16Hex, 8)) { "SDMMAC 必须为 8 字节 (16位 Hex)" }
        val metaKey = sdmMetaReadKeyHex.hexToByteArray()
        val fileKey = sdmFileReadKeyHex.hexToByteArray()

        val cbcDec = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(metaKey, "AES"), IvParameterSpec(ByteArray(16)))
        }
        val plain = cbcDec.doFinal(encryptedPiccData32Hex.hexToByteArray())
        val piccTag = plain[0].toInt() and 0xFF
        require((piccTag and 0x80) != 0) { "PICCData 头标识异常 (0x${"%02X".format(piccTag)})，AES 密钥不匹配" }

        val uid7 = plain.copyOfRange(1, 8)
        val ctr = if ((piccTag and 0x40) != 0) {
            (plain[8].toInt() and 0xFF) or ((plain[9].toInt() and 0xFF) shl 8) or ((plain[10].toInt() and 0xFF) shl 16)
        } else 0

        val sv2 = "3CC300010080".hexToByteArray() + uid7 + plain.copyOfRange(8, 11)
        val sessionMacKey = computeAes128Cmac(fileKey, sv2)
        val fullMac16 = computeAes128Cmac(sessionMacKey, macInputAsciiBytes)
        val expectedCmacHex = ByteArray(8) { idx -> fullMac16[idx * 2 + 1] }.toHexString()
        val match = expectedCmacHex.equals(providedCmac16Hex.trim(), ignoreCase = true)

        Ntag424SdmVerifyResult(
            uid7Hex = uid7.toHexString(),
            readCounter = ctr,
            cmacValid = match,
            expectedCmac8Hex = expectedCmacHex,
            providedCmac8Hex = providedCmac16Hex.uppercase(),
            summaryZh = if (match) {
                "NTAG 424 DNA 金融级 SUN 防伪验证通过！真实 UID=${uid7.toHexString(":")}，第 $ctr 次动态刷卡"
            } else {
                "NTAG 424 DNA CMAC 签名不匹配（疑似重放篡改或 FileReadKey 不一致）"
            }
        )
    }

    // ==================== 3. MIFARE Ultralight C (MF0ICU2) 2-Key 3DES 双向认证 ====================

    /**
     * 对 MIFARE Ultralight C 执行标准 ISO/IEC 9798-2 双倍长 3DES 双向挑战应答认证 (0x1A -> 0xAF)：
     * 出厂默认 16 字节密钥为 "49454D4B41455242214E4143554F5946" ("BREAKMEIFYOUCAN!" 小端序列)
     */
    fun authenticateUltralightC3Des(
        tag: TagHandle,
        key16Bytes: ByteArray = "49454D4B41455242214E4143554F5946".hexToByteArray()
    ): Result<String> = runCatching {
        require(key16Bytes.size == 16) { "Ultralight C 3DES 密钥必须为 16 字节" }
        val key24 = key16Bytes + key16Bytes.copyOfRange(0, 8) // K1 || K2 || K1 构成标准 24 字节 DESede 密钥

        val nfcA = tag.nfcA() ?: error("当前标签不支持 NfcA 通道")
        nfcA.useConnected { raw ->
            // Step 1: 发送 0x1A 0x00 请求卡片随机数 ek(RndB)，响应首字节应为 0xAF + 8B ek(RndB)
            val step1Resp = raw.transceive(byteArrayOf(0x1A, 0x00))
            require(step1Resp.size == 9 && (step1Resp[0].toInt() and 0xFF) == 0xAF) {
                "Ultralight C 认证握手失败：响应非 0xAF (${step1Resp.toHexString()})"
            }
            val encRndB = step1Resp.copyOfRange(1, 9)

            // 解密 RndB (IV = 0^8)
            val dec1 = Cipher.getInstance("DESede/CBC/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key24, "DESede"), IvParameterSpec(ByteArray(8)))
            }
            val rndB = dec1.doFinal(encRndB)
            val rndBRotated = rotateLeft1Byte(rndB)

            // 生成终端随机数 RndA，拼接 RndA || RndB' 并以 IV = encRndB 进行 3DES-CBC 加密
            val rndA = ByteArray(8).also { SecureRandom().nextBytes(it) }
            val enc2 = Cipher.getInstance("DESede/CBC/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key24, "DESede"), IvParameterSpec(encRndB))
            }
            val tokenAB = enc2.doFinal(rndA + rndBRotated)

            // Step 2: 发送 0xAF + 16B ek(RndA || RndB')，期待返回 0x00 + 8B ek(RndA')
            val step2Resp = raw.transceive(byteArrayOf(0xAF.toByte()) + tokenAB)
            require(step2Resp.size == 9 && step2Resp[0].toInt() == 0x00) { "Ultralight C 密钥错误，卡片拒绝认证" }

            val dec2 = Cipher.getInstance("DESede/CBC/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key24, "DESede"), IvParameterSpec(tokenAB.copyOfRange(8, 16)))
            }
            val cardRndARotated = dec2.doFinal(step2Resp.copyOfRange(1, 9))
            require(cardRndARotated.contentEquals(rotateLeft1Byte(rndA))) { "双向认证失败：卡片返回的 RndA' 校验不匹配" }
            "MIFARE Ultralight C 双向 3DES 硬件认证成功"
        }
    }

    internal fun rotateLeft1Byte(data8: ByteArray): ByteArray =
        data8.copyOfRange(1, data8.size) + byteArrayOf(data8[0])
}
