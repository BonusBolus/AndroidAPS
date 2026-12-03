package app.aaps.core.nssdk.remotemodel

import app.aaps.core.nssdk.localmodel.treatment.NSTherapyEvent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The `aapsLook` object of a treatment: how AAPS drew a therapy event on its treatment belt, for an own
 * analysis app. Nightscout stores it and does not show it; other readers ignore it. Fields that are not
 * set are left out. Example: `{"color":"#2E7D32","opacity":45,"icon":"bike","source":"scene","id":"..","name":"Sport"}`
 */
internal fun aapsLookOf(look: NSTherapyEvent.Look): JsonObject = buildJsonObject {
    look.color?.let { put("color", it) }        // "#RRGGBB"
    put("opacity", look.opacity)                // percent, of the bar of an event with a duration
    look.icon?.let { put("icon", it) }          // key of an AAPS scene icon, e.g. "bike"
    look.source?.let { put("source", it) }      // "scene" or "automation"
    look.id?.let { put("id", it) }              // id of that scene or rule
    look.name?.let { put("name", it) }          // its name at the time of the event
}
