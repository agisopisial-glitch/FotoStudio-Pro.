package com.fotostudio.pro

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.provider.MediaStore
import android.content.ContentValues
import android.util.Base64
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.ByteArrayOutputStream
import android.widget.Toast
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val pickCode = 42
    private val imageExportExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webViewClient = WebViewClient()
        web.addJavascriptInterface(Bridge(), "Android")
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView?, callback: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                startActivityForResult(intent, pickCode)
                return true
            }
        }
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    override fun onBackPressed() {
        if (!::web.isInitialized) {
            super.onBackPressed()
            return
        }
        web.evaluateJavascript(
            "window.fspHandleAndroidBack ? window.fspHandleAndroidBack() : false"
        ) { handled ->
            if (handled != "true") super@MainActivity.onBackPressed()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickCode) {
            val result = if (resultCode == Activity.RESULT_OK && data?.data != null) arrayOf(data.data!!) else null
            fileCallback?.onReceiveValue(result)
            fileCallback = null
        }
    }

    inner class Bridge {
        @JavascriptInterface fun saveProcessedImage(dataUrl: String, fileName: String, paramsJson: String): Boolean {
            val result = processAndSave(dataUrl, fileName, paramsJson)
            runOnUiThread {
                Toast.makeText(this@MainActivity, result.second, Toast.LENGTH_LONG).show()
            }
            return result.first
        }

        @JavascriptInterface fun saveProcessedImageAsync(dataUrl: String, fileName: String, paramsJson: String, requestId: String) {
            imageExportExecutor.execute {
                val result = processAndSave(dataUrl, fileName, paramsJson)
                runOnUiThread {
                    Toast.makeText(this@MainActivity, result.second, Toast.LENGTH_LONG).show()
                    if (!isFinishing && ::web.isInitialized) {
                        val id = JSONObject.quote(requestId)
                        val message = JSONObject.quote(result.second)
                        web.evaluateJavascript("window.onNativeExportResult && window.onNativeExportResult($id, ${result.first}, $message)", null)
                    }
                }
            }
        }

        private fun processAndSave(dataUrl: String, fileName: String, paramsJson: String): Pair<Boolean, String> {
            var source: Bitmap? = null
            var processed: Bitmap? = null
            var savedUri: Uri? = null
            try {
                val bytes = Base64.decode(dataUrl.substringAfter(","), Base64.DEFAULT)
                val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    ?: return false to "Foto tidak bisa dibaca untuk ekspor."
                processed = NativeImageEngine.process(source!!, JSONObject(paramsJson))

                val mime = when {
                    fileName.endsWith(".png", true) -> "image/png"
                    fileName.endsWith(".webp", true) -> "image/webp"
                    else -> "image/jpeg"
                }
                val format = when (mime) {
                    "image/png" -> Bitmap.CompressFormat.PNG
                    "image/webp" -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                    else -> Bitmap.CompressFormat.JPEG
                }
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FotoStudio")
                }
                savedUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false to "Penyimpanan foto tidak tersedia."
                val ok = contentResolver.openOutputStream(savedUri!!)?.use {
                    processed!!.compress(format, if (mime == "image/jpeg") 95 else 100, it)
                } ?: false
                if (!ok) {
                    contentResolver.delete(savedUri!!, null, null)
                    return false to "Ekspor gagal saat menyimpan foto."
                }
                return true to "Foto selesai diproses dan tersimpan di Pictures/FotoStudio."
            } catch (e: OutOfMemoryError) {
                savedUri?.let { contentResolver.delete(it, null, null) }
                return false to "RAM tidak cukup untuk memproses foto ini. Coba foto berukuran lebih kecil."
            } catch (e: Throwable) {
                savedUri?.let { contentResolver.delete(it, null, null) }
                return false to "Ekspor native gagal: ${e.message ?: "kesalahan pemrosesan"}"
            } finally {
                if (processed !== source) processed?.recycle()
                source?.recycle()
            }
        }

        @JavascriptInterface fun saveImage(dataUrl: String, fileName: String) {
            try {
                val bytes = Base64.decode(dataUrl.substringAfter(","), Base64.DEFAULT)
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, when { fileName.endsWith(".png", ignoreCase = true) -> "image/png"; fileName.endsWith(".webp", ignoreCase = true) -> "image/webp"; fileName.endsWith(".tiff", ignoreCase = true) || fileName.endsWith(".tif", ignoreCase = true) -> "image/tiff"; fileName.endsWith(".gif", ignoreCase = true) -> "image/gif"; else -> "image/jpeg" })
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FotoStudio")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    runOnUiThread { Toast.makeText(this@MainActivity, "Tersimpan di Pictures/FotoStudio", Toast.LENGTH_LONG).show() }
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this@MainActivity, "Gagal menyimpan foto", Toast.LENGTH_SHORT).show() }
            }
        }
        @JavascriptInterface fun saveHeic(dataUrl: String, fileName: String): Boolean {
            if (Build.VERSION.SDK_INT < 30) return false
            try {
                val bytes = Base64.decode(dataUrl.substringAfter(","), Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
                val stream = ByteArrayOutputStream()
                val format = Bitmap.CompressFormat.valueOf("HEIC")
                val ok = bitmap.compress(format, 90, stream)
                bitmap.recycle()
                if (!ok) return false
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/heic")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FotoStudio")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
                contentResolver.openOutputStream(uri)?.use { it.write(stream.toByteArray()) } ?: return false
                runOnUiThread { Toast.makeText(this@MainActivity, "HEIC tersimpan di Pictures/FotoStudio", Toast.LENGTH_LONG).show() }
                return true
            } catch (e: Exception) { return false }
        }
    }
}
