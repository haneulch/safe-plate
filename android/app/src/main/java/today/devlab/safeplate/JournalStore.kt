package today.devlab.safeplate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID
import org.json.JSONObject

class JournalPhotoProvider : FileProvider()

internal data class MealMemory(val photo: File, val savedAt: Long, val note: String)

internal class JournalStore(private val context: Context) {
    private val root = File(context.noBackupFilesDir, "food-journal")
    private val drafts = File(context.cacheDir, "journal-drafts")
    private val captures = File(context.cacheDir, "journal-captures")

    fun capture(id: String) = File(captures, "$id.jpg")
    fun draft(id: String) = File(drafts, "$id.jpg")

    fun captureUri(id: String): Uri {
        captures.mkdirs()
        return FileProvider.getUriForFile(context, context.packageName + ".journal.photos", capture(id))
    }

    private fun entries(folder: File) = folder.listFiles().orEmpty().filter { it.isDirectory && !it.isHidden }

    fun counts(): Map<String, Int> = entries(root).associate { it.name to entries(it).size }

    fun memories(dish: String): List<MealMemory> = entries(File(root, dish)).map { dir ->
        val record = JSONObject(File(dir, "entry.json").readText())
        MealMemory(File(dir, "photo.jpg"), record.getLong("date"), record.getString("note"))
    }.sortedWith(compareByDescending<MealMemory> { it.savedAt }.thenByDescending { it.photo.path })

    fun preparePhoto(id: String, uri: Uri) {
        val target = draft(id)
        if (target.isFile) return
        drafts.mkdirs()
        val temp = File.createTempFile("photo-", ".part", drafts)
        try {
            val bitmap = readPhoto(uri)
            try {
                temp.outputStream().use {
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 89, it)) throw IOException("JPEG")
                    it.fd.sync()
                }
            } finally {
                bitmap.recycle()
            }
            if (!temp.renameTo(target)) throw IOException("Cannot prepare photo")
        } finally {
            temp.delete()
        }
    }

    private fun readPhoto(uri: Uri): Bitmap {
        val resolver = context.contentResolver
        fun stream() = resolver.openInputStream(uri) ?: throw IOException("Cannot open photo")
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        stream().use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth < 1 || options.outHeight < 1) throw IOException("Unsupported image")
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) / sample > 2560) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        val bitmap = stream().use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Cannot decode photo")
        val orientation = try {
            stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        } catch (_: IOException) {
            1
        }
        val matrix = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(-90f); postScale(-1f, 1f) }
                8 -> setRotate(-90f)
            }
            val scale = minOf(1f, 1600f / maxOf(bitmap.width, bitmap.height))
            postScale(scale, scale)
        }
        if (matrix.isIdentity) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            .also { if (it !== bitmap) bitmap.recycle() }
    }

    fun save(dish: String, entryId: String, photo: File, note: String) {
        val folder = File(root, dish)
        val entry = File(folder, entryId)
        if (entry.isDirectory) return
        folder.mkdirs()
        val stage = File(folder, ".${UUID.randomUUID()}")
        if (!stage.mkdir()) throw IOException("Cannot create entry")
        try {
            photo.copyTo(File(stage, "photo.jpg"))
            val record = JSONObject().put("date", System.currentTimeMillis()).put("note", note.trim())
            File(stage, "entry.json").writeText(record.toString())
            if (!stage.renameTo(entry) && !entry.isDirectory) throw IOException("Cannot save entry")
        } finally {
            stage.deleteRecursively()
        }
    }
}
