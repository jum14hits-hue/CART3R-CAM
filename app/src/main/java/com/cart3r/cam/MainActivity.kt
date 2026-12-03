package com.cart3r.cam

import android.app.AlertDialog
import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private lateinit var root: FrameLayout
    private lateinit var preview: PreviewView
    private lateinit var info: TextView
    private lateinit var status: TextView
    private lateinit var zoomLabel: TextView
    private lateinit var gridOverlay: GridOverlay
    private lateinit var cameraExecutor: java.util.concurrent.ExecutorService

    private var provider: ProcessCameraProvider? = null
    private var camera: androidx.camera.core.Camera? = null
    private var imageCapture: ImageCapture? = null

    private var facing = CameraSelector.LENS_FACING_BACK
    private var zoom = 1f
    private var minZoom = 1f
    private var maxZoom = 1f
    private var ev = 0
    private var evMin = 0
    private var evMax = 0

    private var photoMode = "ẢNH"
    private var aspect = "4:3"
    private var flashMode = ImageCapture.FLASH_MODE_OFF
    private var timerSeconds = 0
    private var burstCount = 1
    private var watermarkEnabled = true
    private var watermarkText = "CART3R CAM"
    private var showGrid = true
    private var gridType = 0
    private var selectedLook = "Tự nhiên"
    private var lookIntensity = 100
    private var recentUri: Uri? = null
    private var captureBusy = false

    private val handler = Handler(Looper.getMainLooper())
    private val looks = listOf(
        "Tự nhiên", "Vivid", "Film", "Cinematic", "ARRI 2049",
        "Kodak Gold", "Kodak Portra", "Leica", "Hasselblad",
        "Zeiss", "Fuji Chrome", "Fuji Velvia", "Pastel",
        "Moody", "Vintage", "B&W", "Warm", "Cool"
    )
    private val modes = listOf("ẢNH", "CHÂN DUNG", "ĐÊM", "PRO", "MACRO")

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) startCamera() else toast("Cần cấp quyền camera để sử dụng ứng dụng.")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraExecutor = Executors.newSingleThreadExecutor()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        createInterface()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) startCamera() else permissionLauncher.launch(Manifest.permission.CAMERA)
        hideSystemBars()
    }

    private fun createInterface() {
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))

        gridOverlay = GridOverlay()
        root.addView(gridOverlay, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setBackgroundColor(0x55000000)
        }
        top.addView(label("CART3R CAM", 18, true),
            LinearLayout.LayoutParams(0, dp(48), 1f))
        info = label("AUTO • 1.0x", 12)
        top.addView(info)
        top.addView(smallButton("⚙") { showSettings() })
        root.addView(top, FrameLayout.LayoutParams(-1, dp(58), Gravity.TOP))

        val zoomBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        zoomLabel = label("1.0x", 14, true).apply { gravity = Gravity.CENTER }
        zoomBox.addView(zoomLabel)
        val zoomRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        listOf("0.6x", "1x", "2x", "5x").forEach { z ->
            zoomRow.addView(smallButton(z) {
                val v = z.removeSuffix("x").toFloatOrNull() ?: 1f
                setZoom(v.coerceIn(minZoom, maxZoom))
            })
        }
        zoomBox.addView(zoomRow)
        val zp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        zp.bottomMargin = dp(225)
        root.addView(zoomBox, zp)

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(18))
            setBackgroundColor(0xD9000000.toInt())
        }

        val modeScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val modeRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        modes.forEach { m ->
            modeRow.addView(smallButton(m) { selectMode(m) })
        }
        modeScroll.addView(modeRow)
        bottom.addView(modeScroll, LinearLayout.LayoutParams(-1, dp(42)))

        status = label("Chạm để lấy nét • Giữ để khóa AE/AF", 11).apply {
            gravity = Gravity.CENTER
        }
        bottom.addView(status, LinearLayout.LayoutParams(-1, dp(28)))

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }
        controls.addView(smallButton("ẢNH") { openGallery() })
        controls.addView(smallButton("LẬT") { switchCamera() })
        val shutter = Button(this).apply {
            text = "●"
            textSize = 31f
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF38D66B.toInt())
            setOnClickListener { beginCapture() }
        }
        controls.addView(shutter, LinearLayout.LayoutParams(dp(76), dp(66)).apply {
            setMargins(dp(12), 0, dp(12), 0)
        })
        controls.addView(smallButton("TỶ LỆ") { chooseAspect() })
        controls.addView(smallButton("MÀU") { showLooks() })
        bottom.addView(controls)

        val tools = LinearLayout(this).apply { gravity = Gravity.CENTER }
        tools.addView(smallButton("PRO") { showProPanel() })
        tools.addView(smallButton("WATERMARK") { toggleWatermark() })
        tools.addView(smallButton("LƯỚI") { toggleGrid() })
        tools.addView(smallButton("FLASH") { cycleFlash() })
        bottom.addView(tools)

        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        installGestures()
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                provider = future.get()
                bindCamera()
            } catch (e: Exception) {
                toast("Không mở được camera: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val p = provider ?: return
        val selector = CameraSelector.Builder().requireLensFacing(facing).build()
        val previewUseCase = Preview.Builder().build().also {
            it.setSurfaceProvider(preview.surfaceProvider)
        }
        val captureBuilder = ImageCapture.Builder()
            .setCaptureMode(
                if (photoMode == "ĐÊM") ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                else ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            )
            .setFlashMode(flashMode)
        imageCapture = captureBuilder.build()
        try {
            p.unbindAll()
            camera = p.bindToLifecycle(this, selector, previewUseCase, imageCapture)
            camera?.cameraInfo?.zoomState?.observe(this) {
                if (it != null) {
                    minZoom = it.minZoomRatio
                    maxZoom = it.maxZoomRatio
                    zoom = it.zoomRatio
                    updateInfo()
                }
            }
            camera?.cameraInfo?.exposureState?.let {
                evMin = it.exposureCompensationRange.lower
                evMax = it.exposureCompensationRange.upper
                ev = it.exposureCompensationIndex
            }
            updateInfo()
        } catch (e: Exception) {
            toast("Lỗi cấu hình camera: ${e.message}")
        }
    }

    private fun selectMode(mode: String) {
        photoMode = mode
        status.text = when (mode) {
            "ẢNH" -> "Chụp ảnh tự động"
            "CHÂN DUNG" -> "Chân dung: hiệu ứng xóa phông phụ thuộc thiết bị"
            "ĐÊM" -> "Đêm: ưu tiên chất lượng và thời gian phơi sáng"
            "PRO" -> "Pro: điều chỉnh EV; ISO/shutter/MF cần tích hợp Camera2 riêng"
            else -> "Macro: dùng camera/lấy nét gần nếu thiết bị hỗ trợ"
        }
        bindCamera()
    }

    private fun switchCamera() {
        facing = if (facing == CameraSelector.LENS_FACING_BACK)
            CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        bindCamera()
    }

    private fun setZoom(value: Float) {
        zoom = value.coerceIn(minZoom, maxZoom)
        camera?.cameraControl?.setZoomRatio(zoom)
        updateInfo()
    }

    private fun updateInfo() {
        val step = camera?.cameraInfo?.exposureState?.exposureCompensationStep?.toFloat() ?: 0f
        val evValue = ev * step
        info.text = String.format(Locale.US, "%s • EV %+.1f • %.1fx", photoMode, evValue, zoom)
        zoomLabel.text = String.format(Locale.US, "%.1fx", zoom)
    }

    private fun installGestures() {
        val scale = ScaleGestureDetector(this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    setZoom(zoom * detector.scaleFactor)
                    return true
                }
            })
        var downX = 0f
        var downY = 0f
        var moved = false
        var locked = false
        var longRunnable: Runnable? = null
        preview.setOnTouchListener { _, e ->
            scale.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x; downY = e.y; moved = false; locked = false
                    longRunnable = Runnable {
                        locked = true
                        focusAt(downX, downY, true)
                    }
                    handler.postDelayed(longRunnable!!, 650)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(e.x - downX) > dp(12).toFloat() ||
                        kotlin.math.abs(e.y - downY) > dp(12).toFloat()) {
                        moved = true
                        longRunnable?.let { handler.removeCallbacks(it) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    longRunnable?.let { handler.removeCallbacks(it) }
                    if (!moved && !locked && e.pointerCount == 1) focusAt(e.x, e.y, false)
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    longRunnable?.let { handler.removeCallbacks(it) }
                    true
                }
                else -> true
            }
        }
    }

    private fun focusAt(x: Float, y: Float, lock: Boolean) {
        val point = preview.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point)
            .setAutoCancelDuration(if (lock) 5 else 3,
                java.util.concurrent.TimeUnit.SECONDS)
            .build()
        camera?.cameraControl?.startFocusAndMetering(action)
        status.text = if (lock) "Đã yêu cầu khóa AE/AF tại điểm chạm"
            else "Đang lấy nét tại điểm chạm"
    }

    private fun beginCapture() {
        if (captureBusy) return
        captureBusy = true
        if (timerSeconds > 0) {
            var remaining = timerSeconds
            status.text = "Chụp sau ${remaining}s"
            val tick = object : Runnable {
                override fun run() {
                    remaining--
                    if (remaining <= 0) captureSeries(0)
                    else {
                        status.text = "Chụp sau ${remaining}s"
                        handler.postDelayed(this, 1000)
                    }
                }
            }
            handler.postDelayed(tick, 1000)
        } else captureSeries(0)
    }

    private fun captureSeries(index: Int) {
        if (index >= burstCount) {
            captureBusy = false
            status.text = "Đã hoàn tất chụp"
            return
        }
        val cap = imageCapture
        if (cap == null) {
            captureBusy = false
            toast("Camera chưa sẵn sàng.")
            return
        }
        val file = File(cacheDir, "cart3r_${System.currentTimeMillis()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        cap.takePicture(options, cameraExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                val uri = processAndSave(file)
                file.delete()
                runOnUiThread {
                    if (uri != null) {
                        recentUri = uri
                        status.text = "Đã lưu ảnh ${index + 1}/$burstCount"
                    } else toast("Không lưu được ảnh.")
                    if (index + 1 < burstCount) handler.postDelayed({ captureSeries(index + 1) }, 180)
                    else {
                        captureBusy = false
                        toast("Đã chụp xong.")
                    }
                }
            }
            override fun onError(exception: ImageCaptureException) {
                file.delete()
                runOnUiThread {
                    captureBusy = false
                    toast("Lỗi chụp ảnh: ${exception.message}")
                }
            }
        })
    }

    private fun processAndSave(file: File): Uri? {
        var source: Bitmap? = null
        var output: Bitmap? = null
        return try {
            source = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            output = cropToAspect(source, aspect)
            if (selectedLook != "Tự nhiên") {
                val styled = Bitmap.createBitmap(output.width, output.height, Bitmap.Config.ARGB_8888)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                paint.colorFilter = ColorMatrixColorFilter(makeColorMatrix(selectedLook, lookIntensity / 100f))
                Canvas(styled).drawBitmap(output, 0f, 0f, paint)
                if (output !== source) output.recycle()
                output = styled
            }
            if (watermarkEnabled) drawWatermark(output)
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "CART3R_${stamp()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CART3R CAM")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            contentResolver.openOutputStream(uri)?.use { output.compress(Bitmap.CompressFormat.JPEG, 96, it) }
            if (Build.VERSION.SDK_INT >= 29) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                contentResolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            null
        } finally {
            if (output != null && output !== source && !output.isRecycled) output.recycle()
            if (source != null && !source.isRecycled) source.recycle()
        }
    }

    private fun cropToAspect(src: Bitmap, ratio: String): Bitmap {
        if (ratio == "Toàn màn hình") return src
        val target = when (ratio) {
            "4:3" -> 4f / 3f
            "3:4" -> 3f / 4f
            "16:9" -> 16f / 9f
            "9:16" -> 9f / 16f
            "1:1" -> 1f
            else -> return src
        }
        val current = src.width.toFloat() / src.height
        val w: Int
        val h: Int
        if (current > target) {
            h = src.height
            w = (h * target).toInt().coerceAtLeast(1)
        } else {
            w = src.width
            h = (w / target).toInt().coerceAtLeast(1)
        }
        val x = (src.width - w) / 2
        val y = (src.height - h) / 2
        return Bitmap.createBitmap(src, x, y, w, h)
    }

    private fun drawWatermark(bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (bitmap.width * 0.035f).coerceIn(22f, 58f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setShadowLayer(5f, 1f, 2f, Color.BLACK)
        }
        val date = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault()).format(Date())
        val first = watermarkText
        val second = "$date  •  $photoMode  •  $aspect"
        val margin = bitmap.width * 0.045f
        val bottom = bitmap.height - margin
        canvas.drawText(first, margin, bottom - paint.textSize * 1.25f, paint)
        paint.textSize *= 0.62f
        canvas.drawText(second, margin, bottom, paint)
    }

    private fun makeColorMatrix(name: String, intensity: Float): ColorMatrix {
        val sat = when (name) {
            "Vivid", "Fuji Velvia" -> 1.35f
            "Film", "Kodak Gold", "Kodak Portra" -> 1.12f
            "Cinematic", "ARRI 2049" -> 1.16f
            "Leica", "Hasselblad", "Zeiss" -> 1.14f
            "Pastel" -> 0.88f
            "Moody", "Vintage" -> 0.82f
            "B&W" -> 0f
            else -> 1f
        }
        val s = 1f + (sat - 1f) * intensity
        val contrast = if (name in listOf("Vivid", "Cinematic", "ARRI 2049", "Moody")) 1.1f else 1f
        val c = 1f + (contrast - 1f) * intensity
        val offset = 128f * (1f - c)
        val matrix = ColorMatrix(floatArrayOf(
            c,0f,0f,0f,offset, 0f,c,0f,0f,offset,
            0f,0f,c,0f,offset, 0f,0f,0f,1f,0f
        ))
        matrix.postConcat(ColorMatrix().apply { setSaturation(s) })
        return matrix
    }

    private fun chooseAspect() {
        val choices = arrayOf("4:3", "16:9", "1:1", "3:4", "9:16", "Toàn màn hình")
        AlertDialog.Builder(this).setTitle("Tỷ lệ khung hình")
            .setSingleChoiceItems(choices, choices.indexOf(aspect)) { d, which ->
                aspect = choices[which]
                status.text = "Tỷ lệ ảnh: $aspect"
                d.dismiss()
            }.setNegativeButton("Đóng", null).show()
    }

    private fun showSettings() {
        val items = arrayOf("Hẹn giờ: ${timerSeconds}s", "Chụp liên tiếp: $burstCount ảnh",
            "Watermark: ${if (watermarkEnabled) "BẬT" else "TẮT"}",
            "Đổi chữ watermark", "Lưới căn ảnh: ${if (showGrid) "BẬT" else "TẮT"}",
            "Kiểu lưới", "Mở thư viện")
        AlertDialog.Builder(this).setTitle("Cài đặt chụp ảnh")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> chooseTimer()
                    1 -> chooseBurst()
                    2 -> toggleWatermark()
                    3 -> editWatermark()
                    4 -> toggleGrid()
                    5 -> chooseGrid()
                    6 -> openGallery()
                }
            }.show()
    }

    private fun chooseTimer() {
        val options = arrayOf("Tắt", "3 giây", "5 giây", "10 giây")
        val values = intArrayOf(0, 3, 5, 10)
        AlertDialog.Builder(this).setTitle("Hẹn giờ")
            .setSingleChoiceItems(options, values.indexOf(timerSeconds)) { d, i ->
                timerSeconds = values[i]; d.dismiss(); toast("Hẹn giờ: ${timerSeconds}s")
            }.show()
    }

    private fun chooseBurst() {
        val options = arrayOf("1 ảnh", "3 ảnh", "5 ảnh")
        val values = intArrayOf(1, 3, 5)
        AlertDialog.Builder(this).setTitle("Chụp liên tiếp")
            .setSingleChoiceItems(options, values.indexOf(burstCount)) { d, i ->
                burstCount = values[i]; d.dismiss(); toast("Chụp liên tiếp: $burstCount ảnh")
            }.show()
    }

    private fun editWatermark() {
        val input = EditText(this).apply { setText(watermarkText); hint = "Nội dung watermark" }
        AlertDialog.Builder(this).setTitle("Chữ watermark").setView(input)
            .setPositiveButton("Lưu") { _, _ ->
                watermarkText = input.text.toString().trim().ifBlank { "CART3R CAM" }
            }.setNegativeButton("Hủy", null).show()
    }

    private fun toggleWatermark() {
        watermarkEnabled = !watermarkEnabled
        toast("Watermark ${if (watermarkEnabled) "đã bật" else "đã tắt"}")
    }

    private fun toggleGrid() {
        showGrid = !showGrid
        gridOverlay.invalidate()
        toast("Lưới ${if (showGrid) "đã bật" else "đã tắt"}")
    }

    private fun chooseGrid() {
        val names = arrayOf("3×3", "Đường chéo", "Tắt")
        AlertDialog.Builder(this).setTitle("Kiểu lưới")
            .setSingleChoiceItems(names, gridType) { d, i ->
                gridType = i
                showGrid = i != 2
                gridOverlay.invalidate()
                d.dismiss()
            }.show()
    }

    private fun showLooks() {
        AlertDialog.Builder(this).setTitle("CART3R Color Looks")
            .setItems(looks.toTypedArray()) { _, i ->
                selectedLook = looks[i]
                toast("Đã chọn look: $selectedLook (áp dụng vào ảnh lưu)")
            }.show()
    }

    private fun showProPanel() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        layout.addView(label("Bù sáng EV", 14, true))
        val seek = SeekBar(this).apply {
            max = (evMax - evMin).coerceAtLeast(1)
            progress = (ev - evMin).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {
                    if (user) {
                        ev = evMin + p
                        camera?.cameraControl?.setExposureCompensationIndex(ev)
                        updateInfo()
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        layout.addView(seek)
        layout.addView(label("ISO / tốc độ màn trập / MF thủ công chưa được bật trong bản này.", 12))
        AlertDialog.Builder(this).setTitle("PRO CAMERA").setView(layout)
            .setPositiveButton("Đóng", null).show()
    }

    private fun cycleFlash() {
        flashMode = when (flashMode) {
            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        imageCapture?.flashMode = flashMode
        toast("Flash: " + when (flashMode) {
            ImageCapture.FLASH_MODE_AUTO -> "AUTO"
            ImageCapture.FLASH_MODE_ON -> "ON"
            else -> "OFF"
        })
    }

    private fun openGallery() {
        try {
            val intent = if (recentUri != null) {
                android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                    setDataAndType(recentUri, "image/*")
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else android.content.Intent(android.content.Intent.ACTION_VIEW,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            startActivity(intent)
        } catch (_: Exception) { toast("Không tìm thấy ứng dụng thư viện.") }
    }

    private inner class GridOverlay : View(this) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x99FFFFFF.toInt()
            strokeWidth = dp(1).toFloat()
            style = Paint.Style.STROKE
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!showGrid) return
            val w = width.toFloat()
            val h = height.toFloat()
            if (gridType == 0) {
                for (i in 1..2) {
                    canvas.drawLine(w * i / 3f, 0f, w * i / 3f, h, paint)
                    canvas.drawLine(0f, h * i / 3f, w, h * i / 3f, paint)
                }
            } else if (gridType == 1) {
                canvas.drawLine(0f, 0f, w, h, paint)
                canvas.drawLine(w, 0f, 0f, h, paint)
            }
        }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    private fun label(value: String, size: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size.toFloat(); setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun smallButton(value: String, action: () -> Unit) =
        Button(this).apply {
            text = value; textSize = 10f; isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF292D2B.toInt())
            setPadding(dp(5), dp(2), dp(5), dp(2))
            setOnClickListener { action() }
        }

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { provider?.unbindAll(); cameraExecutor.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }
}
