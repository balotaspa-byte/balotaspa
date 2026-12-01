package com.byrios.balotaspa.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Native replacements for the web share helpers (shareImage.ts / shareGeneratedImage.ts / shareReportPdf.ts). */
object Share {
    private fun sharedDir(context: Context): File = File(context.cacheDir, "shared").apply { mkdirs() }

    private fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    suspend fun writePng(context: Context, bitmap: Bitmap, fileName: String): File = withContext(Dispatchers.IO) {
        val file = File(sharedDir(context), fileName)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        file
    }

    suspend fun shareBitmap(context: Context, bitmap: Bitmap, fileName: String, title: String = "Compartir") {
        val file = writePng(context, bitmap, fileName)
        shareFile(context, file, "image/png", title)
    }

    fun shareFile(context: Context, file: File, mime: String, title: String = "Compartir") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uriFor(context, file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareText(context: Context, text: String, title: String = "Compartir") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Saves a PNG in Pictures/BalotasPa (web "Descargar"). */
    suspend fun saveToGallery(context: Context, bitmap: Bitmap, fileName: String): Uri = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BalotasPa")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("No se pudo guardar la imagen.")
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ?: error("No se pudo guardar la imagen.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        uri
    }

    /** Writes a single-page or multi-page PDF from bitmaps (each bitmap = one page at its pixel size). */
    suspend fun writePdf(context: Context, pages: List<Bitmap>, fileName: String): File = withContext(Dispatchers.IO) {
        val document = android.graphics.pdf.PdfDocument()
        try {
            pages.forEachIndexed { index, page ->
                val info = android.graphics.pdf.PdfDocument.PageInfo.Builder(page.width, page.height, index + 1).create()
                val pdfPage = document.startPage(info)
                pdfPage.canvas.drawBitmap(page, 0f, 0f, null)
                document.finishPage(pdfPage)
            }
            val file = File(sharedDir(context), fileName)
            FileOutputStream(file).use { document.writeTo(it) }
            file
        } finally {
            document.close()
        }
    }
}
