package dev.klosek.sectors.common.protocol

enum class ErrorCode(val code: Int) {
    HANDLER_FAILED(1),
    UNKNOWN_TYPE(2),
    MALFORMED_PAYLOAD(3),
    VERSION_MISMATCH(4),
    OVERLOADED(5);

    companion object {
        fun fromCode(code: Int): ErrorCode? = entries.firstOrNull { it.code == code }
    }
}
