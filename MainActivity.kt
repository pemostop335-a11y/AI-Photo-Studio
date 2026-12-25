package com.aiphotostudio.app

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private var original: Bitmap? = null
    private var edited: Bitmap? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { loadImage(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(16,16,26)
        window.navigationBarColor = Color.rgb(16,16,26)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
            setBackgroundColor(Color.rgb(16,16,26))
        }
        val title = TextView(this).apply {
            text = "AI PHOTO STUDIO"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title)
        val subtitle = TextView(this).apply {
            text = "Editor foto offline • Semua proses di perangkat"
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(4), 0, dp(12))
        }
        root.addView(subtitle)

        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(35,35,48))
            contentDescription = "Pratinjau foto"
        }
        root.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))

        status = TextView(this).apply {
            text = "Pilih foto untuk mulai mengedit."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(10), 0, dp(8))
        }
        root.addView(status)

        val openSave = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        openSave.addView(makeButton("Pilih Foto", true) { pickImage.launch("image/*") },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
        openSave.addView(makeButton("Simpan", true) { saveImage() },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
        root.addView(openSave)

        addSectionLabel(root, "PENINGKATAN OTOMATIS")
        addButtonRow(root, listOf(
            "Auto Enhance" to { applyFilter("auto") },
            "Tajamkan" to { applyFilter("sharpen") },
            "Kurangi Noise" to { applyFilter("smooth") }
        ))
        addSectionLabel(root, "FILTER & WARNA")
        addButtonRow(root, listOf(
            "Hitam Putih" to { applyFilter("bw") },
            "Sepia" to { applyFilter("sepia") },
            "Vivid" to { applyFilter("vivid") }
        ))
        addButtonRow(root, listOf(
            "Terangkan" to { applyFilter("bright") },
            "Kontras" to { applyFilter("contrast") },
            "Reset" to { resetImage() }
        ))
        addSectionLabel(root, "ALAT FOTO")
        addButtonRow(root, listOf(
            "Putar 90°" to { rotateImage() },
            "Balik" to { flipImage() }
        ))

        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun addSectionLabel(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply {
            this.text = text
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(164,145,255))
            setPadding(0, dp(14), 0, dp(6))
        })
    }

    private fun addButtonRow(parent: LinearLayout, items: List<Pair<String, () -> Unit>>) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEachIndexed { index, item ->
            row.addView(makeButton(item.first, false, item.second),
                LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                    if (index > 0) marginStart = dp(6)
                })
        }
        parent.addView(row)
    }

    private fun makeButton(label: String, primary: Boolean, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(if (primary) Color.rgb(105,78,230) else Color.rgb(43,43,61))
            setOnClickListener { action() }
        }

    private fun loadImage(uri: Uri) {
        try {
            val bmp = if (Build.VERSION.SDK_INT >= 28) {
                val source = ImageDecoder.createSource(contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxSide = 2048
                    val scale = min(1f, maxSide.toFloat() / max(info.size.width, info.size.height))
                    decoder.setTargetSize(
                        max(1, (info.size.width * scale).toInt()),
                        max(1, (info.size.height * scale).toInt())
                    )
                }
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.getBitmap(contentResolver, uri)
            }
            original = bmp.copy(Bitmap.Config.ARGB_8888, true)
            edited = original
            showBitmap()
            status.text = "Foto siap diedit. Pemrosesan berjalan offline."
        } catch (e: Exception) {
            status.text = "Gagal membuka foto: ${e.localizedMessage}"
        }
    }

    private fun showBitmap() {
        preview.setImageBitmap(edited)
    }

    private fun applyFilter(mode: String) {
        val src = edited ?: run { status.text = "Pilih foto terlebih dahulu."; return }
        status.text = "Memproses..."
        Thread {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(src.width * src.height)
            src.getPixels(pixels, 0, src.width, 0, 0, src.width, src.height)
            when (mode) {
                "sharpen" -> sharpen(src, out)
                "smooth" -> smooth(src, out)
                else -> {
                    for (i in pixels.indices) {
                        val c = pixels[i]
                        var r = Color.red(c).toFloat()
                        var g = Color.green(c).toFloat()
                        var b = Color.blue(c).toFloat()
                        when (mode) {
                            "bw" -> {
                                val y = 0.299f*r + 0.587f*g + 0.114f*b
                                r=y; g=y; b=y
                            }
                            "sepia" -> {
                                val nr = 0.393f*r + 0.769f*g + 0.189f*b
                                val ng = 0.349f*r + 0.686f*g + 0.168f*b
                                val nb = 0.272f*r + 0.534f*g + 0.131f*b
                                r=nr; g=ng; b=nb
                            }
                            "vivid" -> {
                                r = (r-128f)*1.22f+128f
                                g = (g-128f)*1.22f+128f
                                b = (b-128f)*1.22f+128f
                            }
                            "bright" -> { r+=24f; g+=24f; b+=24f }
                            "contrast" -> {
                                r=(r-128f)*1.25f+128f
                                g=(g-128f)*1.25f+128f
                                b=(b-128f)*1.25f+128f
                            }
                            "auto" -> {
                                val y=0.299f*r+0.587f*g+0.114f*b
                                val factor= if(y<115f) 1.12f else 1.04f
                                r=(r-110f)*factor+118f
                                g=(g-110f)*factor+118f
                                b=(b-110f)*factor+118f
                            }
                        }
                        pixels[i] = Color.argb(Color.alpha(c), clamp(r), clamp(g), clamp(b))
                    }
                    out.setPixels(pixels, 0, src.width, 0, 0, src.width, src.height)
                }
            }
            runOnUiThread {
                edited = out
                showBitmap()
                status.text = "Selesai: $mode • Offline"
            }
        }.start()
    }

    private fun clamp(v: Float) = v.toInt().coerceIn(0,255)

    private fun sharpen(src: Bitmap, dst: Bitmap) {
        val w=src.width; val h=src.height
        val p=IntArray(w*h); src.getPixels(p,0,w,0,0,w,h)
        val out=IntArray(w*h)
        for(y in 0 until h) for(x in 0 until w) {
            val i=y*w+x
            if(x==0 || y==0 || x==w-1 || y==h-1) { out[i]=p[i]; continue }
            for(ch in 0..2) {
                fun v(xx:Int, yy:Int):Int {
                    val c=p[yy*w+xx]
                    return when(ch){0->Color.red(c);1->Color.green(c);else->Color.blue(c)}
                }
                val center=v(x,y)*5 - v(x-1,y)-v(x+1,y)-v(x,y-1)-v(x,y+1)
                val old=out[i]
                val a=if(ch==0) clamp(center.toFloat()) else if(ch==1) Color.green(old) else Color.blue(old)
                out[i]=when(ch) {
                    0 -> Color.argb(255,a,0,0)
                    1 -> Color.argb(255,Color.red(old),a,0)
                    else -> Color.argb(255,Color.red(old),Color.green(old),clamp(center.toFloat()))
                }
            }
        }
        dst.setPixels(out,0,w,0,0,w,h)
    }

    private fun smooth(src: Bitmap, dst: Bitmap) {
        val canvas=Canvas(dst)
        val paint=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        paint.colorFilter=android.graphics.ColorMatrixColorFilter(
            floatArrayOf(
                0.92f,0.04f,0.04f,0f,0f,
                0.04f,0.92f,0.04f,0f,0f,
                0.04f,0.04f,0.92f,0f,0f,
                0f,0f,0f,1f,0f
            )
        )
        canvas.drawBitmap(src,0f,0f,paint)
    }

    private fun resetImage() {
        edited = original?.copy(Bitmap.Config.ARGB_8888, true)
        showBitmap()
        status.text = "Foto dikembalikan ke aslinya."
    }

    private fun rotateImage() {
        val src=edited ?: return
        val matrix=Matrix().apply { postRotate(90f) }
        edited=Bitmap.createBitmap(src,0,0,src.width,src.height,matrix,true)
        showBitmap(); status.text="Foto diputar 90°."
    }

    private fun flipImage() {
        val src=edited ?: return
        val matrix=Matrix().apply { preScale(-1f,1f) }
        edited=Bitmap.createBitmap(src,0,0,src.width,src.height,matrix,true)
        showBitmap(); status.text="Foto dibalik horizontal."
    }

    private fun saveImage() {
        val bmp=edited ?: run { status.text="Belum ada foto untuk disimpan."; return }
        try {
            val name="AI_Photo_Studio_${System.currentTimeMillis()}.jpg"
            val values=ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME,name)
                put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg")
                if(Build.VERSION.SDK_INT>=29) put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/AI Photo Studio")
            }
            val uri=contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values)
            if(uri==null) { status.text="Gagal membuat file."; return }
            contentResolver.openOutputStream(uri).use { stream ->
                if(stream==null) throw Exception("Tidak bisa membuka file")
                bmp.compress(Bitmap.CompressFormat.JPEG,95,stream)
            }
            status.text="Tersimpan di Galeri: Pictures/AI Photo Studio"
        } catch(e:Exception) {
            status.text="Gagal menyimpan: ${e.localizedMessage}"
        }
    }

    private fun dp(v:Int)= (v*resources.displayMetrics.density).toInt()
}
