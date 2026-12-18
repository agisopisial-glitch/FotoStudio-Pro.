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

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val pickCode = 42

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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickCode) {
            val result = if (resultCode == Activity.RESULT_OK && data?.data != null) arrayOf(data.data!!) else null
            fileCallback?.onReceiveValue(result)
            fileCallback = null
        }
    }

    inner class Bridge {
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
