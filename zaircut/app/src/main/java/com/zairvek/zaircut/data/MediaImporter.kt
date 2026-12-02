package com.zairvek.zaircut.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.media3.common.MimeTypes
import com.zairvek.zaircut.core.model.Ids
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.core.pack.Relink
import com.zairvek.zaircut.engine.ProjectFiles
import java.io.File

/** Lee metadatos de archivos elegidos por el usuario y crea [MediaAsset]. */
class MediaImporter(private val context: Context) {
    private val cr: ContentResolver = context.contentResolver

    class ImportError(val uri: Uri, message: String) : Exception(message)

    /** Mantiene el acceso al archivo tras reiniciar (selector de documentos y selector de fotos). */
    fun persist(uri: Uri) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return
        runCatching { cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun import(uri: Uri, origin: MediaOrigin = MediaOrigin.IMPORTED, persistAccess: Boolean = true): MediaAsset {
        if (persistAccess) persist(uri)
        var name = uri.lastPathSegment ?: "archivo"
        var size = -1L
        var modified = 0L
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching {
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
                        c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { if (!c.isNull(it)) size = c.getLong(it) }
                    }
                }
                cr.query(uri, arrayOf(MediaStore.MediaColumns.DATE_MODIFIED), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED).takeIf { it >= 0 }?.let { modified = c.getLong(it) * 1000 }
                }
            }
        } else if (uri.scheme == "file") {
            val f = File(uri.path!!); name = f.name; size = f.length(); modified = f.lastModified()
        }
        val mime = (if (uri.scheme == ContentResolver.SCHEME_CONTENT) cr.getType(uri) else null) ?: guessMime(name)
        val kind = when {
            mime.startsWith("image/") -> MediaKind.IMAGE
            mime.startsWith("audio/") -> MediaKind.AUDIO
            mime.startsWith("video/") -> MediaKind.VIDEO
            else -> throw ImportError(uri, "Formato no admitido: $mime")
        }
        val r = MediaMetadataRetriever()
        try {
            if (kind == MediaKind.IMAGE) {
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts); true } ?: throw ImportError(uri, "No se puede abrir el archivo")
                if (opts.outWidth <= 0 || opts.outHeight <= 0) throw ImportError(uri, "Imagen no válida")
                var rot = 0
                runCatching { cr.openInputStream(uri)?.use { rot = androidx.exifinterface.media.ExifInterface(it).rotationDegrees } }
                return MediaAsset(Ids.new("med"), uri.toString(), kind, name, 0, opts.outWidth, opts.outHeight, rot, 0f, false, false, size, mime, false, modified, origin)
            }
            r.setDataSource(context, uri)
            val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000
            val hasVideo = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toFloatOrNull() ?: 0f
            val fps = if (frames > 0 && dur > 0) frames / (dur / 1e6f) else (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull() ?: 0f)
            val transfer = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)?.toIntOrNull() ?: 0
            // 6 = ST2084 (PQ), 7 = HLG en MediaFormat.COLOR_TRANSFER_*
            val hdr = transfer == 6 || transfer == 7
            if (dur <= 0) throw ImportError(uri, "No se pudo leer la duración")
            val realKind = if (kind == MediaKind.VIDEO && !hasVideo) MediaKind.AUDIO else kind
            return MediaAsset(Ids.new("med"), uri.toString(), realKind, name, dur, w, h, rot, fps, hasAudio, hasVideo, size, mime, hdr, modified, origin)
        } catch (e: ImportError) {
            throw e
        } catch (e: Exception) {
            throw ImportError(uri, "No se pudo leer: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            r.release()
        }
    }

    /** Importa un archivo propio de la app (grabación, cámara, TTS, derivado). */
    fun importFile(file: File, origin: MediaOrigin, files: ProjectFiles? = null): MediaAsset {
        val a = import(Uri.fromFile(file), origin, persistAccess = false)
        return if (files != null && file.absolutePath.startsWith(files.dir.absolutePath)) a.copy(copiedPath = files.rel(file)) else a
    }

    /** Copia el archivo dentro del proyecto (para que no dependa de que el original siga ahí). */
    fun copyIntoProject(a: MediaAsset, files: ProjectFiles): MediaAsset {
        if (a.copiedPath != null) return a
        val ext = a.displayName.substringAfterLast('.', "bin").take(5)
        val dst = File(files.dir, "media/${a.id}.$ext").apply { parentFile?.mkdirs() }
        cr.openInputStream(Uri.parse(a.uri))?.use { i -> dst.outputStream().use { i.copyTo(it) } } ?: throw ImportError(Uri.parse(a.uri), "No se puede copiar")
        return a.copy(copiedPath = files.rel(dst))
    }

    /** Busca en la galería archivos que coincidan con un recurso movido o renombrado. */
    fun findCandidates(a: MediaAsset): List<Relink.Candidate> {
        val collection = when (a.kind) {
            MediaKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            MediaKind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaKind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val out = ArrayList<Relink.Candidate>()
        runCatching {
            cr.query(collection, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.DATE_MODIFIED),
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ? OR ${MediaStore.MediaColumns.SIZE} = ?", arrayOf(a.displayName, a.sizeBytes.toString()), null)?.use { c ->
                while (c.moveToNext()) {
                    val uri = android.content.ContentUris.withAppendedId(collection, c.getLong(0))
                    out += Relink.Candidate(uri.toString(), c.getString(1) ?: "", c.getLong(2), c.getLong(3) * 1000, c.getLong(4) * 1000)
                }
            }
        }
        return out
    }

    companion object {
        fun guessMime(name: String): String = when (name.substringAfterLast('.').lowercase()) {
            "mp4", "m4v" -> MimeTypes.VIDEO_MP4; "mov" -> "video/quicktime"; "webm" -> MimeTypes.VIDEO_WEBM; "mkv" -> "video/x-matroska"; "3gp" -> "video/3gpp"
            "jpg", "jpeg" -> MimeTypes.IMAGE_JPEG; "png" -> MimeTypes.IMAGE_PNG; "webp" -> MimeTypes.IMAGE_WEBP; "heic", "heif" -> "image/heif"; "gif" -> "image/gif"; "bmp" -> "image/bmp"
            "mp3" -> MimeTypes.AUDIO_MPEG; "m4a", "aac" -> MimeTypes.AUDIO_AAC; "wav" -> MimeTypes.AUDIO_WAV; "ogg", "oga" -> MimeTypes.AUDIO_OGG; "flac" -> MimeTypes.AUDIO_FLAC; "opus" -> MimeTypes.AUDIO_OPUS
            else -> "application/octet-stream"
        }
    }
}
