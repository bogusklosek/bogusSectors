package dev.klosek.sectors.common.protocol

enum class GoAwayReason(val code: Int) {
    SHUTDOWN(1),
    REPLACED(2);

    companion object {
        fun fromCode(code: Int): GoAwayReason? = entries.firstOrNull { it.code == code }
    }
}
