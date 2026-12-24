// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.bluetooth

import java.util.UUID

/** The service a watch offers a companion: spec/protocol.md, "Bluetooth binding". */
internal object CompanionService {
    val SERVICE: UUID = UUID.fromString("4a430001-5a1e-4f7b-9d2c-6b0f3e8a71d5")
    val INFO: UUID = UUID.fromString("4a430002-5a1e-4f7b-9d2c-6b0f3e8a71d5")
    val INBOX: UUID = UUID.fromString("4a430003-5a1e-4f7b-9d2c-6b0f3e8a71d5")
    val OUTBOX: UUID = UUID.fromString("4a430004-5a1e-4f7b-9d2c-6b0f3e8a71d5")

    /** The client configuration of a characteristic, by which notifications are switched on. */
    val CONFIGURATION: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}

/** What a watch says before it pairs. */
internal data class WatchInfo(
    /** The highest major version it speaks. */
    val major: Int,
    val minor: Int,
    /** It has the key of at least one phone, which need not be this one. */
    val knowsAPhone: Boolean,
) {
    companion object {
        /** A later version may append bytes. Null if there are fewer than the first one has. */
        fun parse(value: ByteArray): WatchInfo? {
            if (value.size < 4) return null
            return WatchInfo(
                major = value[0].toInt() and 0xff,
                minor = value[1].toInt() and 0xff,
                knowsAPhone = value[2].toInt() and 1 != 0,
            )
        }
    }
}
