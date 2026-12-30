package tvtp.node.util

private val SIZE_RE = Regex("""([\d.]+)\s*([KMGT]?B)""", RegexOption.IGNORE_CASE)

fun parseSizeBytes(label: String?): Long? {
    if (label.isNullOrBlank()) return null
    val m = SIZE_RE.find(label.trim()) ?: return null
    val amount = m.groupValues[1].toDoubleOrNull() ?: return null
    val unit = m.groupValues[2].uppercase()
    val mult = when {
        unit == "B" -> 1.0
        unit.startsWith("K") -> 1024.0
        unit.startsWith("M") -> 1024.0 * 1024
        unit.startsWith("G") -> 1024.0 * 1024 * 1024
        unit.startsWith("T") -> 1024.0 * 1024 * 1024 * 1024
        else -> return null
    }
    return (amount * mult).toLong()
}
