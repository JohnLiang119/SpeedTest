package com.johnliang119.speedtest.update

/**
 * SemVer 逐段比較數字（與 AVD 的 compareSemVer 相同規則）：
 * 去掉開頭的非數字（如 `v`），以 `.` 分段，非數字段視為 0，長度不足補 0。
 * 回傳 1（a 較新）、0（相同）、-1（a 較舊）。
 */
object SemVer {
    fun compare(a: String, b: String): Int {
        val pa = parse(a)
        val pb = parse(b)
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }

    /** 自 tag（如 `v1.0.7`）取出版本號；取不到回傳空字串。 */
    fun fromTag(tag: String?): String = tag.orEmpty().replace(Regex("^[^0-9]*"), "")

    private fun parse(v: String): List<Int> =
        fromTag(v).split('.').map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
}
