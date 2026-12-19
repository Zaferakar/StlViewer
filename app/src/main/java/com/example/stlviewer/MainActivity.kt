package com.example.stlviewer

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {

    private lateinit var glView: StlGLView
    private lateinit var info: TextView

    private val palette = listOf(
        floatArrayOf(0.35f, 0.65f, 0.95f), // mavi
        floatArrayOf(0.85f, 0.85f, 0.85f), // gri
        floatArrayOf(0.95f, 0.55f, 0.20f), // turuncu
        floatArrayOf(0.40f, 0.80f, 0.45f), // yeşil
        floatArrayOf(0.90f, 0.35f, 0.40f), // kırmızı
        floatArrayOf(0.75f, 0.50f, 0.90f)  // mor
    )
    private var colorIndex = 0

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { load(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        glView = StlGLView(this)
        info = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 13f
            setPadding(32, 32, 32, 0)
            text = "Bir STL dosyası açın"
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(16, 16, 16, 24)
        }
        fun addButton(label: String, onClick: () -> Unit) {
            val b = Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { onClick() }
            }
            bar.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        addButton("Aç") { picker.launch(arrayOf("*/*")) }
        addButton("Tel kafes") {
            glView.renderer.wireframe = !glView.renderer.wireframe
            glView.requestRender()
        }
        addButton("Izgara") {
            glView.renderer.showGrid = !glView.renderer.showGrid
            glView.requestRender()
        }
        addButton("Renk") {
            colorIndex = (colorIndex + 1) % palette.size
            glView.renderer.color = palette[colorIndex]
            glView.requestRender()
        }

        val root = FrameLayout(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(0xFF1F2126.toInt())
            addView(glView)
            addView(info, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
            addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }
        setContentView(root)

        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Başka bir uygulamadan (WhatsApp, dosya yöneticisi, Drive...) gelen STL'yi açar. */
    private fun handleIntent(i: Intent?) {
        i ?: return
        val uri: Uri? = when (i.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND ->
                if (Build.VERSION.SDK_INT >= 33)
                    i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else
                    @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        uri?.let { load(it) }
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: ""
            }
        } catch (_: Throwable) { }
        return uri.lastPathSegment ?: ""
    }

    private fun load(uri: Uri) {
        info.text = "Yükleniyor…"
        thread {
            try {
                val name = displayName(uri)
                val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                val model = StlParser.parse(bytes)
                val text = String.format(
                    Locale.getDefault(),
                    "%s\n%,d üçgen\nBoyut: %.1f × %.1f × %.1f (mm)\nHacim: %.2f cm³",
                    name, model.triangleCount, model.sizeX, model.sizeY, model.sizeZ,
                    model.volume / 1000.0
                )
                runOnUiThread {
                    glView.showModel(model)
                    info.text = text
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    info.text = "Hata"
                    Toast.makeText(this, "Açılamadı: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onPause() { super.onPause(); glView.onPause() }
    override fun onResume() { super.onResume(); glView.onResume() }
}
