/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.meals

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

/** Shared camera/gallery preprocessing. Decode orientation, resize, then drop EXIF. */
object MealPhotos {
    fun prepare(context: Context, uri: Uri): String {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val scale = minOf(1.0, 1024.0 / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize(maxOf(1, (info.size.width * scale).toInt()), maxOf(1, (info.size.height * scale).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)
            require(out.size() <= 600000) { "사진이 너무 큽니다. 다른 사진을 선택해 주세요." }
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally { bitmap.recycle() }
    }
}
