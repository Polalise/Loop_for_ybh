/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.meals

import org.json.JSONArray
import org.json.JSONObject

/** Lossless storage transform. Migration must validate the original before writing either part. */
internal object MealPayload {
    data class Parts(val payload: JSONObject?, val photo: String?)

    fun split(payload: JSONObject?): Parts {
        if (payload == null) return Parts(null, null)
        // optString would silently turn a non-string (including JSON null on Android) into text.
        val photo = (payload.opt("photo") as? String)?.takeIf { it.isNotEmpty() }
        val copy = copyObject(payload)
        if (photo != null) copy.put("photo", "")
        return Parts(copy, photo)
    }

    fun join(payload: JSONObject?, photo: String?): JSONObject? {
        if (photo == null) return payload?.let(::copyObject)
        require(photo.isNotEmpty() && payload != null && payload.opt("photo") == "") {
            "Photo requires an empty slot in an active meal"
        }
        return copyObject(payload).put("photo", photo)
    }

    // Copy containers without serializing numbers through a second (possibly lossy) parser.
    private fun copyObject(value: JSONObject): JSONObject = JSONObject().apply {
        for (key in value.keys()) put(key, copyValue(value.get(key)))
    }

    private fun copyValue(value: Any): Any = when (value) {
        is JSONObject -> copyObject(value)
        is JSONArray -> JSONArray().apply {
            for (index in 0 until value.length()) put(copyValue(value.get(index)))
        }
        else -> value
    }
}
