package com.uphill.app.platform

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Something to do with a picture. [run] is given a name for its file and returns what to tell the user, if anything. */
class PictureAction(val label: String, val run: suspend (ImageBitmap, String) -> String?)

@Composable
fun rememberPictureActions(): List<PictureAction> {
    val context = LocalContext.current
    return remember(context) {
        listOfNotNull(
            PictureAction("Share") { picture, name -> if (share(context, picture, name)) null else "It couldn\u2019t be shared. Try again." },
            // Before Android 10 this needed access to every file on the phone; sharing it to a gallery app does the same.
            if (Build.VERSION.SDK_INT >= 29) PictureAction("Save picture") { picture, name ->
                if (save(context, picture, name)) "Saved to Pictures." else "It couldn\u2019t be saved. Is there room on the phone?"
            } else null,
        )
    }
}

private fun write(picture: ImageBitmap, to: OutputStream) =
    // The picture may live in graphics memory, which can't be written out directly.
    check(picture.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false).compress(Bitmap.CompressFormat.PNG, 100, to))

private suspend fun share(context: Context, picture: ImageBitmap, name: String): Boolean = runCatching {
    val uri = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "pictures").apply { deleteRecursively(); mkdirs() }
        val file = File(folder, name)
        file.outputStream().use { write(picture, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.pictures", file)
    }
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri) // lets the share sheet show the picture
    context.startActivity(Intent.createChooser(send, null))
}.isSuccess

private suspend fun save(context: Context, picture: ImageBitmap, name: String): Boolean = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < 29) return@withContext false
    val resolver = context.contentResolver
    val about = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Uphill")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, about) }.getOrNull() ?: return@withContext false
    runCatching {
        resolver.openOutputStream(uri)!!.use { write(picture, it) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    }.onFailure { resolver.delete(uri, null, null) }.isSuccess
}
