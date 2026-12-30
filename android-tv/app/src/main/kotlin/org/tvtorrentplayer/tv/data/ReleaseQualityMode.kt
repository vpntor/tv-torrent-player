package org.tvtorrentplayer.tv.data

enum class ReleaseQualityMode {
    ORDINARY,
    LIGHTER,
    DISC,
    ;

    companion object {
        fun fromStored(raw: String?): ReleaseQualityMode? = when (raw?.trim()?.uppercase()) {
            ORDINARY.name -> ORDINARY
            LIGHTER.name -> LIGHTER
            DISC.name -> DISC
            else -> null
        }

        fun migrate(stored: String?, legacyMaxReleaseSizeGb: Int?): ReleaseQualityMode {
            fromStored(stored)?.let { return it }
            return when (legacyMaxReleaseSizeGb) {
                null, 0, 4, 8, 15 -> ORDINARY
                else -> ORDINARY
            }
        }
    }
}
