package cn.nfctoolbox.protocol

import cn.nfctoolbox.core.HexUtils.hexToByteArray
import cn.nfctoolbox.model.SignatureVerifyStatus
import cn.nfctoolbox.nfc.NfcAPort
import cn.nfctoolbox.nfc.UltralightPort
import cn.nfctoolbox.nfc.useConnected
import org.bouncycastle.asn1.sec.SECNamedCurves
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECPublicKeyParameters
import org.bouncycastle.crypto.signers.ECDSASigner
import java.math.BigInteger
import java.security.MessageDigest

object SignatureVerifier {

    private val NXP_PUBLIC_KEYS_SECP128R1 = listOf(
        "04494E1A386D3D3CFE3DC10E5DE68A499B1C202DB5B132393E89ED19FE5BE8BC61",
        "044F6D3F294DEA5737F0F46FFEE88A356EED95695DD7E0C27A591E6F6F65962BAF",
        "048878A2A2D3D33F1277B14A8201948C784E2C1B9C0A6A0A99B9D5A52C1F5899C1"
    )

    fun readOriginalitySignature(ultralightPort: UltralightPort?, nfcAPort: NfcAPort?): ByteArray? {
        val cmd = byteArrayOf(0x3C, 0x00)
        if (ultralightPort != null) {
            val sig = runCatching { ultralightPort.useConnected { it.transceive(cmd) } }.getOrNull()
            if (sig != null && sig.size == 32) return sig
        }
        if (nfcAPort != null) {
            val sig = runCatching { nfcAPort.useConnected { it.transceive(cmd) } }.getOrNull()
            if (sig != null && sig.size == 32) return sig
        }
        return null
    }

    fun verifyNxpEccSignature(uid: ByteArray, signature32: ByteArray?): SignatureVerifyStatus {
        if (signature32 == null || signature32.size != 32) return SignatureVerifyStatus.NOT_SUPPORTED
        if (signature32.all { it == 0.toByte() } || signature32.all { it == 0xFF.toByte() }) {
            return SignatureVerifyStatus.INVALID_CLONE
        }
        if (uid.size != 7) return SignatureVerifyStatus.SIGNATURE_PRESENT_UNVERIFIED

        val x9 = SECNamedCurves.getByName("secp128r1") ?: return SignatureVerifyStatus.SIGNATURE_PRESENT_UNVERIFIED
        val domain = ECDomainParameters(x9.curve, x9.g, x9.n, x9.h)
        val r = BigInteger(1, signature32.copyOfRange(0, 16))
        val s = BigInteger(1, signature32.copyOfRange(16, 32))

        val candidateDigests = listOf(
            uid,
            MessageDigest.getInstance("SHA-1").digest(uid).copyOfRange(0, 16)
        )

        for (pubHex in NXP_PUBLIC_KEYS_SECP128R1) {
            val point = runCatching { x9.curve.decodePoint(pubHex.hexToByteArray()) }.getOrNull() ?: continue
            val pubKeyParams = ECPublicKeyParameters(point, domain)
            for (msg in candidateDigests) {
                val signer = ECDSASigner()
                signer.init(false, pubKeyParams)
                if (runCatching { signer.verifySignature(msg, r, s) }.getOrDefault(false)) {
                    return SignatureVerifyStatus.GENUINE_NXP
                }
            }
        }
        return SignatureVerifyStatus.INVALID_CLONE
    }
}
