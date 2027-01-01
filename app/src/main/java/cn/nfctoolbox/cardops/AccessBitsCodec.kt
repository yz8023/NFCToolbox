package cn.nfctoolbox.cardops

object AccessBitsCodec {

    val FACTORY_DEFAULT_ACCESS_BYTES = byteArrayOf(0xFF.toByte(), 0x07, 0x80.toByte(), 0x69)
    val READ_ONLY_LOCKED_ACCESS_BYTES = byteArrayOf(0x07, 0x8F.toByte(), 0x0F, 0x69)
    val KEYB_PROTECTED_WRITE_ACCESS_BYTES = byteArrayOf(0x78, 0x77, 0x88.toByte(), 0x69)

    data class BlockAccessPermission(
        val groupIndex: Int,
        val c1: Int,
        val c2: Int,
        val c3: Int,
        val canReadWithKeyA: Boolean,
        val canWriteWithKeyA: Boolean,
        val canReadWithKeyB: Boolean,
        val canWriteWithKeyB: Boolean,
        val descriptionZh: String
    )

    fun isValidAccessBits(access3: ByteArray): Boolean {
        if (access3.size < 3) return false
        val b6 = access3[0].toInt() and 0xFF
        val b7 = access3[1].toInt() and 0xFF
        val b8 = access3[2].toInt() and 0xFF

        val c1Inv = b6 and 0x0F
        val c2Inv = (b6 ushr 4) and 0x0F
        val c3Inv = b7 and 0x0F
        val c1 = (b7 ushr 4) and 0x0F
        val c2 = b8 and 0x0F
        val c3 = (b8 ushr 4) and 0x0F

        return (c1 xor c1Inv) == 0x0F && (c2 xor c2Inv) == 0x0F && (c3 xor c3Inv) == 0x0F
    }

    fun encodeAccessBits(groupsC1C2C3: List<Triple<Int, Int, Int>>, gpb: Byte = 0x69): ByteArray {
        require(groupsC1C2C3.size == 4) { "必须提供 4 个组 (0..3) 的 C1/C2/C3 位" }
        var c1 = 0; var c2 = 0; var c3 = 0
        groupsC1C2C3.forEachIndexed { idx, (b1, b2, b3) ->
            c1 = c1 or ((b1 and 1) shl idx)
            c2 = c2 or ((b2 and 1) shl idx)
            c3 = c3 or ((b3 and 1) shl idx)
        }
        val c1Inv = c1.inv() and 0x0F
        val c2Inv = c2.inv() and 0x0F
        val c3Inv = c3.inv() and 0x0F

        val byte6 = ((c2Inv shl 4) or c1Inv).toByte()
        val byte7 = ((c1 shl 4) or c3Inv).toByte()
        val byte8 = ((c3 shl 4) or c2).toByte()
        return byteArrayOf(byte6, byte7, byte8, gpb)
    }

    fun decodeAccessBits(accessBytes: ByteArray): List<BlockAccessPermission>? {
        if (!isValidAccessBits(accessBytes)) return null
        val b7 = accessBytes[1].toInt() and 0xFF
        val b8 = accessBytes[2].toInt() and 0xFF
        val c1All = (b7 ushr 4) and 0x0F
        val c2All = b8 and 0x0F
        val c3All = (b8 ushr 4) and 0x0F

        return (0..3).map { g ->
            val c1 = (c1All ushr g) and 1
            val c2 = (c2All ushr g) and 1
            val c3 = (c3All ushr g) and 1
            val code = (c1 shl 2) or (c2 shl 1) or c3

            if (g < 3) {
                when (code) {
                    0b000 -> BlockAccessPermission(g, c1, c2, c3, true, true, true, true, "Key A/B 均可读写（出厂默认）")
                    0b010 -> BlockAccessPermission(g, c1, c2, c3, true, false, true, false, "Key A/B 只读，禁止写入")
                    0b100 -> BlockAccessPermission(g, c1, c2, c3, true, false, true, true, "Key A/B 可读，仅 Key B 可写")
                    0b110 -> BlockAccessPermission(g, c1, c2, c3, true, false, true, true, "值块模式：Key A/B 可读，仅 Key B 可写/充值")
                    0b001 -> BlockAccessPermission(g, c1, c2, c3, true, false, true, false, "值块扣款模式：不可直接写")
                    0b011 -> BlockAccessPermission(g, c1, c2, c3, false, false, true, true, "仅 Key B 可读写，Key A 禁用")
                    0b101 -> BlockAccessPermission(g, c1, c2, c3, false, false, true, false, "仅 Key B 只读，完全禁止写入")
                    else -> BlockAccessPermission(g, c1, c2, c3, false, false, false, false, "永久锁死（不可读不可写）")
                }
            } else {
                val trailerWriteA = code in setOf(0b000, 0b001, 0b100)
                val trailerWriteB = code in setOf(0b011, 0b100, 0b101)
                val desc = when (code) {
                    0b001 -> "出厂传输配置（Key A 可读写控制位与密钥，Key B 可读）"
                    0b011, 0b100 -> "安全加密配置（仅 Key B 可修改密钥/控制位）"
                    0b010, 0b110, 0b111 -> "尾块密钥与控制位已锁定只读"
                    else -> "自定义尾块控制配置 ($c1$c2$c3)"
                }
                BlockAccessPermission(3, c1, c2, c3, true, trailerWriteA, true, trailerWriteB, desc)
            }
        }
    }
}
