package com.uphill.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Something to do with a picture. [run] is given a name for its file and returns what to tell the user, if anything. */
class PictureAction(val label: String, val run: suspend (ImageBitmap, String) -> String?)

@Composable
fun rememberPictureActions(): List<PictureAction> = remember {
    listOf(
        PictureAction("Save picture") { picture, name ->
            val dialog = FileDialog(null as Frame?, "Save picture", FileDialog.SAVE).apply {
                File(System.getProperty("user.home"), "Pictures").takeIf { it.isDirectory }?.let { directory = it.path }
                file = name
                isVisible = true
            }
            val chosen = dialog.file?.let { File(dialog.directory, if (it.endsWith(".png", ignoreCase = true)) it else "$it.png") }
            if (chosen == null) null
            else if (savePicture(picture, chosen)) "Saved as ${chosen.name}." else "It couldn\u2019t be saved there. Try another folder."
        },
        PictureAction("Copy") { picture, _ ->
            val copied = runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(CopiedPicture(plain(picture)), null) }.isSuccess
            if (copied) "Copied. Paste it into a message or a document." else "It couldn\u2019t be copied. Try again."
        },
    )
}

internal fun savePicture(picture: ImageBitmap, to: File): Boolean = runCatching { ImageIO.write(plain(picture), "png", to) }.getOrDefault(false)

/** Without transparency, which some programs show as black when it is pasted. */
private fun plain(picture: ImageBitmap): BufferedImage {
    val from = picture.toAwtImage()
    return BufferedImage(from.width, from.height, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().apply { drawImage(from, 0, 0, null); dispose() } }
}

private class CopiedPicture(private val image: BufferedImage) : Transferable {
    override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
    override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor
    override fun getTransferData(flavor: DataFlavor): Any = if (isDataFlavorSupported(flavor)) image else throw UnsupportedFlavorException(flavor)
}
