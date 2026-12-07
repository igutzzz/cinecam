package app.cinecam.record

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import android.util.Log
import app.cinecam.color.CubeLut

/** Keeps the Log→Rec.709 .cube in Documents/CineCam/, ready to drag into DaVinci. */
object LutExport {
    const val NAME = "CineCam_Log_to_Rec709.cube"
    const val DIR = "Documents/CineCam/" // Android allows non-media files only under Download/ or Documents/

    fun ensureExported(context: Context) {
        val r = context.contentResolver
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val where = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
        try {
            // Rewritten on every launch (~1 MB) so the file always matches the current curve.
            val existing = r.query(files, arrayOf(MediaStore.MediaColumns._ID), where, arrayOf(NAME, DIR), null)
                ?.use { if (it.moveToFirst()) ContentUris.withAppendedId(files, it.getLong(0)) else null }
            val u = existing ?: r.insert(files, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, DIR)
            }) ?: return
            r.openOutputStream(u, "wt")?.use { it.write(CubeLut.logToRec709().toByteArray()) }
        } catch (e: Exception) { Log.e("CineCam", "LUT export", e) }
    }
}
