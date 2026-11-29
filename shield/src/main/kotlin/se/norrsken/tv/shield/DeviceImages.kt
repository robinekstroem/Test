package se.norrsken.tv.shield

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Bilder som redan finns på Shield, till exempel skickade med appen Send Files
 * to TV (som lägger dem i mappen Download). Hittas i Androids bildregister
 * (MediaStore) och, om registret inte hunnit se en ny fil, direkt i Download och
 * Pictures. Kräver att appen fått läsa bilder (frågas i inställningarna).
 */
object DeviceImages {
    class Item(val uri: Uri, val name: String, val time: Long)

    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    /** De senaste bilderna, nyast först. */
    fun find(context: Context, limit: Int = 24): List<Item> {
        // Samma bild kan hittas båda vägarna: namn och storlek skiljer dem åt.
        val found = LinkedHashMap<String, Item>()
        runCatching {
            val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_MODIFIED,
                MediaStore.Images.Media.SIZE,
            )
            val order = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            context.contentResolver.query(collection, projection, null, null, order)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val timeColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                while (cursor.moveToNext() && found.size < limit * 2) {
                    val name = cursor.getString(nameColumn) ?: "bild.jpg"
                    val uri = ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                    found.putIfAbsent("$name/${cursor.getLong(sizeColumn)}", Item(uri, name, cursor.getLong(timeColumn) * 1000L))
                }
            }
        }
        for (folder in listOf(Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_PICTURES)) {
            runCatching {
                Environment.getExternalStoragePublicDirectory(folder).walkTopDown().maxDepth(3)
                    .filter { it.isFile && it.extension.lowercase() in EXTENSIONS }
                    .forEach { file ->
                        found.putIfAbsent("${file.name}/${file.length()}", Item(Uri.fromFile(file), file.name, file.lastModified()))
                    }
            }
        }
        return found.values.sortedByDescending { it.time }.take(limit)
    }

    /** En liten bild för listan, ungefär [width] bildpunkter bred. */
    fun thumbnail(context: Context, item: Item, width: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()

    /** Kopierar bilden till appen, som en fil att lägga till bland bakgrunderna. */
    fun copy(context: Context, item: Item): File? = runCatching {
        val folder = File(context.cacheDir, "mottagna").apply { mkdirs() }
        val safe = item.name.filter { it.isLetterOrDigit() || it == '.' || it == '-' }.ifEmpty { "bild.jpg" }
        val target = File(folder, "shield-${System.currentTimeMillis()}-$safe")
        val stream = context.contentResolver.openInputStream(item.uri) ?: return@runCatching null
        stream.use { input -> target.outputStream().use { input.copyTo(it) } }
        target
    }.getOrNull()
}
