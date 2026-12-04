package dev.klosek.sectors.backend.domain.model

@JvmInline
value class SectorId(val value: String) {
    init {
        require(value.isNotBlank()) { "sector id must not be blank, was '$value'" }
    }
}
