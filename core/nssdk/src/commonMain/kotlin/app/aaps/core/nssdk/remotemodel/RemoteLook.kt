package app.aaps.core.nssdk.remotemodel

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The `aapsLook` object of a treatment: how AAPS drew a therapy event on its treatment belt. An own
 * field of AAPS, for an own analysis app. Nightscout stores it and does not show it; other readers
 * ignore it. Null fields are not written.
 */
@Serializable
internal data class RemoteLook(
    @SerialName("color") val color: String? = null,     // "#RRGGBB"
    @SerialName("opacity") val opacity: Int = 100,      // percent, of the bar of an event with a duration
    @SerialName("icon") val icon: String? = null,       // key of an AAPS scene icon, e.g. "bike"
    @SerialName("source") val source: String? = null,   // "scene" or "automation"
    @SerialName("id") val id: String? = null,           // id of that scene or rule
    @SerialName("name") val name: String? = null        // its name at the time of the event
)
