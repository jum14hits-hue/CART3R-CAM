package com.cart3r.cam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.*
import android.view.WindowInsets
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var root: FrameLayout
    private lateinit var preview: PreviewView
    private lateinit var info: TextView
    private lateinit var zoomLabel: TextView
    private lateinit var status: TextView
    private lateinit var shutter: Button
    private lateinit var cameraExecutor: java.util.concurrent.ExecutorService

    private var provider: ProcessCameraProvider? = null
    private var camera: androidx.camera.core.Camera? = null
    private var capture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    private var facing = CameraSelector.LENS_FACING_BACK
    private var zoom = 1f
    private var minZoom = 1f
    private var maxZoom = 1f
    private var ev = 0
    private var evMin = 0
    private var evMax = 0

    private var videoMode = false
    private var recordingNow = false
    private var audioEnabled = true
    private var flashMode = ImageCapture.FLASH_MODE_OFF

    private var selectedStyle = "Tự nhiên"
    private var intensity = 100
    private var recentUri: Uri? = null

    private var panel: LinearLayout? = null
    private var touchStartY = 0f
    private var touchStartEv = 0
    private var longPressLock = false

    private val styles = listOf(
        "Tự nhiên", "Vivid", "Film", "Cinematic",
        "ARRI 2049", "Kodak Gold", "Kodak Portra",
        "Kodak Ektar", "Portra 400", "Leica",
        "Hasselblad (Oppo)", "Zeiss (Vivo)",
        "Fuji Chrome", "Fuji Velvia",
        "OMaster Fairy Tale", "Teal & Orange",
        "Pastel", "Moody", "Vintage", "B&W",
        "Warm", "Cool"
    )

    private val permissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result ->
            if (result[Manifest.permission.CAMERA] == true) {
                startCamera()
            } else {
                toast("Cần cấp quyền camera.")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()

        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        createInterface()

        if (checkSelfPermission(Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA)
            )
        }

        hideSystemBars()
    }

    // --------------------------------------------------
    // GIAO DIỆN
    // --------------------------------------------------

    private fun createInterface() {
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        preview = PreviewView(this).apply {
            implementationMode =
                PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }

        root.addView(
            preview,
            FrameLayout.LayoutParams(-1, -1)
        )

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setBackgroundColor(0x66000000)
        }

        val title = text("CART3R CAM", 17, true)
        top.addView(
            title,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        info = text("AUTO • 1.0x", 12)
        top.addView(info)

        top.addView(
            button("PRO") { showProPanel() }
        )

        root.addView(
            top,
            FrameLayout.LayoutParams(
                -1, dp(52), Gravity.TOP
            )
        )

        val zoomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        zoomLabel = text("1.0x", 14, true)
        zoomLabel.gravity = Gravity.CENTER
        zoomPanel.addView(zoomLabel)

        val zoomSeek = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        if (fromUser) {
                            setZoom(
                                minZoom +
                                    (maxZoom - minZoom) *
                                    progress / 1000f
                            )
                        }
                    }

                    override fun onStartTrackingTouch(
                        seekBar: SeekBar?
                    ) {}

                    override fun onStopTrackingTouch(
                        seekBar: SeekBar?
                    ) {}
                }
            )
        }

        zoomPanel.addView(
            zoomSeek,
            LinearLayout.LayoutParams(dp(190), dp(30))
        )

        val zoomButtons = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        listOf("0.6x", "1x", "2x", "5x").forEach {
            zoomButtons.addView(
                button(it) {
                    val value =
                        it.removeSuffix("x").toFloatOrNull() ?: 1f
                    setZoom(value.coerceIn(minZoom, maxZoom))
                }
            )
        }

        zoomPanel.addView(zoomButtons)

        val zoomParams = FrameLayout.LayoutParams(
            -1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        zoomParams.bottomMargin = dp(150)
        root.addView(zoomPanel, zoomParams)

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(15))
            setBackgroundColor(0xAA000000.toInt())
        }

        status = text(
            "Chạm để lấy nét • Kéo dọc để chỉnh EV",
            11
        )
        status.gravity = Gravity.CENTER
        bottom.addView(
            status,
            LinearLayout.LayoutParams(-1, dp(28))
        )

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        controls.addView(
            button("THƯ VIỆN") { openGallery() }
        )

        controls.addView(
            button("LẬT") { switchCamera() }
        )

        shutter = Button(this).apply {
            text = "●"
            textSize = 28f
            setTextColor(Color.WHITE)
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.rgb(220, 45, 55)
                )
            setOnClickListener {
                if (videoMode) toggleVideo()
                else takePhoto()
            }
        }

        controls.addView(
            shutter,
            LinearLayout.LayoutParams(dp(75), dp(62)).apply {
                setMargins(dp(8), 0, dp(8), 0)
            }
        )

        controls.addView(
            button("ẢNH") {
                videoMode = false
                shutter.text = "●"
                status.text = "Chế độ chụp ảnh"
            }
        )

        controls.addView(
            button("VIDEO") {
                videoMode = true
                shutter.text = "REC"
                status.text = "Chế độ quay video"
            }
        )

        bottom.addView(controls)

        val tools = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        tools.addView(button("MÀU") { showStylePanel() })
        tools.addView(button("PRO") { showProPanel() })
        tools.addView(button("FLASH") { changeFlash() })
        tools.addView(button("AI FRAME") { showAiInfo() })

        bottom.addView(tools)

        root.addView(
            bottom,
            FrameLayout.LayoutParams(
                -1, -2, Gravity.BOTTOM
            )
        )

        setContentView(root)

        installGestures()
    }

    // --------------------------------------------------
    // GESTURE
    // --------------------------------------------------

    private fun installGestures() {
        val scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(
                    detector: ScaleGestureDetector
                ): Boolean {
                    setZoom(zoom * detector.scaleFactor)
                    return true
                }
            }
        )

        preview.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartY = event.y
                    touchStartEv = ev
                    longPressLock = false
                    preview.postDelayed({
                        if (eventStillPressed) {
                            longPressLock = true
                            focusAt(
                                preview.width / 2f,
                                preview.height / 2f,
                                true
                            )
                        }
                    }, 1000)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (
                        event.pointerCount == 1 &&
                        !longPressLock &&
                        abs(event.y - touchStartY) > dp(15)
                    ) {
                        val range =
                            (evMax - evMin).coerceAtLeast(1)

                        val delta = (
                            (touchStartY - event.y) /
                                dp(180f) * range
                            ).toInt()

                        setExposure(
                            (touchStartEv + delta)
                                .coerceIn(evMin, evMax)
                        )
                    }
                    true
                }

                MotionEvent.ACTION_POINTER_DOWN -> true

                MotionEvent.ACTION_UP -> {
                    if (!longPressLock &&
                        event.pointerCount == 1
                    ) {
                        focusAt(event.x, event.y, false)
                    }
                    eventStillPressed = false
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    eventStillPressed = false
                    true
                }

                else -> true
            }
        }
    }

    private var eventStillPressed = false

    // --------------------------------------------------
    // CAMERA
    // --------------------------------------------------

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
        val cameraProvider = provider ?: return

        val selector = CameraSelector.Builder()
            .requireLensFacing(facing)
            .build()

        val previewUseCase = Preview.Builder()
            .build()
            .also {
                it.setSurfaceProvider(preview.surfaceProvider)
            }

        capture = ImageCapture.Builder()
            .setCaptureMode(
                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            )
            .setFlashMode(flashMode)
            .build()

        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(
                    Quality.FHD,
                    FallbackStrategy.lowerQualityOrHigherThan(
                        Quality.SD
                    )
                )
            )
            .build()

        videoCapture = VideoCapture.withOutput(recorder)

        try {
            cameraProvider.unbindAll()

            camera = cameraProvider.bindToLifecycle(
                this,
                selector,
                previewUseCase,
                capture,
                videoCapture
            )

            camera?.cameraInfo?.zoomState?.observe(this) {
                if (it != null) {
                    minZoom = it.minZoomRatio
                    maxZoom = it.maxZoomRatio
                    zoom = it.zoomRatio
                    updateZoom()
                }
            }

            camera?.cameraInfo?.exposureState?.let {
                evMin = it.exposureCompensationRange.lower
                evMax = it.exposureCompensationRange.upper
                ev = it.exposureCompensationIndex
                updateInfo()
            }

            applyPreviewStyle()

        } catch (e: Exception) {
            toast("Lỗi cấu hình camera: ${e.message}")
        }
    }

    private fun switchCamera() {
        if (recordingNow) {
            toast("Dừng quay trước khi đổi camera.")
            return
        }

        facing =
            if (facing == CameraSelector.LENS_FACING_BACK)
                CameraSelector.LENS_FACING_FRONT
            else CameraSelector.LENS_FACING_BACK

        bindCamera()
    }

    private fun setZoom(value: Float) {
        zoom = value.coerceIn(minZoom, maxZoom)
        camera?.cameraControl?.setZoomRatio(zoom)
        updateZoom()
    }

    private fun updateZoom() {
        zoomLabel.text = String.format(
            Locale.US, "%.1fx", zoom
        )
        updateInfo()
    }

    private fun setExposure(value: Int) {
        val state =
            camera?.cameraInfo?.exposureState ?: return

        ev = value.coerceIn(
            state.exposureCompensationRange.lower,
            state.exposureCompensationRange.upper
        )

        camera?.cameraControl?.setExposureCompensationIndex(ev)
        updateInfo()
    }

    private fun updateInfo() {
        val step =
            camera?.cameraInfo?.exposureState
                ?.exposureCompensationStep?.toFloat() ?: 0f

        info.text = String.format(
            Locale.US,
            "EV %+.1f • %.1fx",
            ev * step,
            zoom
        )
    }

    private fun focusAt(
        x: Float,
        y: Float,
        lock: Boolean
    ) {
        val cam = camera ?: return

        val point =
            preview.meteringPointFactory.createPoint(x, y)

        val action = FocusMeteringAction.Builder(point)
            .setAutoCancelDuration(
                if (lock) 10 else 5,
                TimeUnit.MINUTES.takeIf { lock }
                    ?: TimeUnit.SECONDS
            )
            .build()

        cam.cameraControl.startFocusAndMetering(action)

        status.text =
            if (lock) "Đã khóa AE/AF"
            else "Đang lấy nét và đo sáng"
    }

    private fun changeFlash() {
        flashMode = when (flashMode) {
            ImageCapture.FLASH_MODE_OFF ->
                ImageCapture.FLASH_MODE_AUTO

            ImageCapture.FLASH_MODE_AUTO ->
                ImageCapture.FLASH_MODE_ON

            else -> ImageCapture.FLASH_MODE_OFF
        }

        capture?.flashMode = flashMode

        toast(
            when (flashMode) {
                ImageCapture.FLASH_MODE_AUTO -> "Flash AUTO"
                ImageCapture.FLASH_MODE_ON -> "Flash ON"
                else -> "Flash OFF"
            }
        )
    }

    // --------------------------------------------------
    // CHỤP ẢNH
    // --------------------------------------------------

    private fun takePhoto() {
        val imageCapture = capture ?: return

        val file = File(
            cacheDir,
            "cart3r_${System.currentTimeMillis()}.jpg"
        )

        val options =
            ImageCapture.OutputFileOptions.Builder(file).build()

        imageCapture.takePicture(
            options,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(
                    output: ImageCapture.OutputFileResults
                ) {
                    val uri = saveProcessedPhoto(file)

                    runOnUiThread {
                        if (uri != null) {
                            recentUri = uri
                            status.text = "Ảnh đã lưu"
                            toast("Đã lưu ảnh CART3R CAM")
                        } else {
                            toast("Không lưu được ảnh.")
                        }
                    }

                    file.delete()
                }

                override fun onError(
                    exception: ImageCaptureException
                ) {
                    file.delete()
                    runOnUiThread {
                        toast("Lỗi chụp: ${exception.message}")
                    }
                }
            }
        )
    }

    private fun saveProcessedPhoto(file: File): Uri? {
        return try {
            val bitmap =
                BitmapFactory.decodeFile(file.absolutePath)
                    ?: return saveOriginal(file)

            val output = processBitmap(bitmap)

            val values = ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "CART3R_${timestamp()}.jpg"
                )
                put(
                    MediaStore.Images.Media.MIME_TYPE,
                    "image/jpeg"
                )

                if (Build.VERSION.SDK_INT >= 29) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "Pictures/CART3R CAM"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: return null

            contentResolver.openOutputStream(uri)?.use {
                output.compress(
                    Bitmap.CompressFormat.JPEG,
                    95,
                    it
                )
            }

            if (Build.VERSION.SDK_INT >= 29) {
                val done = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                contentResolver.update(uri, done, null, null)
            }

            if (output !== bitmap) output.recycle()
            bitmap.recycle()

            uri

        } catch (e: OutOfMemoryError) {
            saveOriginal(file)
        } catch (e: Exception) {
            saveOriginal(file)
        }
    }

    private fun saveOriginal(file: File): Uri? {
        return try {
            val values = ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "CART3R_${timestamp()}.jpg"
                )
                put(
                    MediaStore.Images.Media.MIME_TYPE,
                    "image/jpeg"
                )

                if (Build.VERSION.SDK_INT >= 29) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "Pictures/CART3R CAM"
                    )
                }
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: return null

            contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }

            uri
        } catch (_: Exception) {
            null
        }
    }

    // --------------------------------------------------
    // XỬ LÝ MÀU ẢNH
    // --------------------------------------------------

    private fun processBitmap(source: Bitmap): Bitmap {
        if (selectedStyle == "Tự nhiên" && intensity == 100) {
            return source
        }

        val output = Bitmap.createBitmap(
            source.width,
            source.height,
            Bitmap.Config.ARGB_8888
        )

        val paint = Paint(
            Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        )

        paint.colorFilter = ColorMatrixColorFilter(
            createColorMatrix(
                selectedStyle,
                intensity / 100f
            )
        )

        Canvas(output).drawBitmap(
            source,
            0f,
            0f,
            paint
        )

        return output
    }

    private fun createColorMatrix(
        style: String,
        amount: Float
    ): ColorMatrix {

        val saturation = when (style) {
            "Vivid", "Fuji Velvia", "Kodak Ektar" -> 1.35f
            "Film", "Kodak Gold", "Kodak Portra" -> 1.12f
            "Cinematic", "ARRI 2049" -> 1.18f
            "Leica", "Hasselblad (Oppo)", "Zeiss (Vivo)" -> 1.16f
            "Pastel", "OMaster Fairy Tale" -> 0.88f
            "Moody", "Vintage" -> 0.82f
            "B&W" -> 0f
            else -> 1f
        }

        val warmth = when (style) {
            "Kodak Gold", "Warm", "Vintage" -> 10f
            "Cool", "Zeiss (Vivo)" -> -8f
            "ARRI 2049", "Cinematic" -> 3f
            else -> 0f
        } * amount

        val contrast = when (style) {
            "Vivid", "Fuji Velvia", "Cinematic",
            "ARRI 2049", "Leica" -> 1.12f

            "Pastel", "OMaster Fairy Tale" -> 0.94f
            "Moody", "Vintage" -> 1.08f
            else -> 1f
        }

        val s = 1f + (saturation - 1f) * amount
        val c = 1f + (contrast - 1f) * amount
        val offset = 128f * (1f - c)

        val matrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, offset + warmth,
                0f, c, 0f, 0f, offset,
                0f, 0f, c, 0f, offset - warmth,
                0f, 0f, 0f, 1f, 0f
            )
        )

        matrix.postConcat(
            ColorMatrix().apply {
                setSaturation(s)
            }
        )

        return matrix
    }

    private fun applyPreviewStyle() {
        if (Build.VERSION.SDK_INT >= 31) {
            preview.setRenderEffect(
                android.graphics.RenderEffect.createColorFilterEffect(
                    ColorMatrixColorFilter(
                        createColorMatrix(
                            selectedStyle,
                            intensity / 100f
                        )
                    )
                )
            )
        }
    }

    // --------------------------------------------------
    // BẢNG MÀU
    // --------------------------------------------------

    private fun showStylePanel() {
        showPanel("CART3R COLOR LOOKS")

        val scroll = HorizontalScrollView(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        styles.forEach { style ->
            row.addView(
                button(style) {
                    selectedStyle = style
                    applyPreviewStyle()
                    status.text = "Look: $style"
                    showStylePanel()
                }
            )
        }

        scroll.addView(row)
        panel?.addView(scroll)

        panel?.addView(
            text("Cường độ màu: $intensity%", 12)
        )

        val seek = SeekBar(this).apply {
            max = 200
            progress = intensity

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        bar: SeekBar?,
                        value: Int,
                        fromUser: Boolean
                    ) {
                        intensity = value
                        applyPreviewStyle()
                    }

                    override fun onStartTrackingTouch(
                        bar: SeekBar?
                    ) {}

                    override fun onStopTrackingTouch(
                        bar: SeekBar?
                    ) {}
                }
            )
        }

        panel?.addView(seek)

        panel?.addView(
            text(
                "Look mô phỏng. Ảnh lưu được áp màu; preview màu trực tiếp cần Android 12 trở lên.",
                11
            )
        )
    }

    // --------------------------------------------------
    // PRO PANEL
    // --------------------------------------------------

    private fun showProPanel() {
        showPanel("PRO CAMERA")

        panel?.addView(
            text("Exposure compensation (EV)", 13)
        )

        val seek = SeekBar(this).apply {
            max = (evMax - evMin).coerceAtLeast(1)
            progress = ev - evMin

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        bar: SeekBar?,
                        value: Int,
                        fromUser: Boolean
                    ) {
                        if (fromUser) setExposure(evMin + value)
                    }

                    override fun onStartTrackingTouch(
                        bar: SeekBar?
                    ) {}

                    override fun onStopTrackingTouch(
                        bar: SeekBar?
                    ) {}
                }
            )
        }

        panel?.addView(seek)

        panel?.addView(
            button("LẤY NÉT TẠI TÂM") {
                focusAt(
                    preview.width / 2f,
                    preview.height / 2f,
                    false
                )
            }
        )

        panel?.addView(
            button("KHÓA AE/AF TẠI TÂM") {
                focusAt(
                    preview.width / 2f,
                    preview.height / 2f,
                    true
                )
            }
        )

        panel?.addView(
            button(
                "ÂM THANH VIDEO: ${if (audioEnabled) "BẬT" else "TẮT"}"
            ) {
                audioEnabled = !audioEnabled
                showProPanel()
            }
        )

        panel?.addView(
            text(
                "ISO, shutter, MF và WB thủ công chưa được bật trong bản này.",
                11
            )
        )
    }

    // --------------------------------------------------
    // VIDEO
    // --------------------------------------------------

    private fun toggleVideo() {
        if (recordingNow) {
            recording?.stop()
            recording = null
            recordingNow = false
            status.text = "Đang hoàn tất video..."
            return
        }

        val video = videoCapture ?: return

        val file = File(
            getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            "CART3R_${timestamp()}.mp4"
        )

        val options =
            FileOutputOptions.Builder(file).build()

        var pending = video.output.prepareRecording(
            this,
            options
        )

        if (
            audioEnabled &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            pending = pending.withAudioEnabled()
        }

        recording = pending.start(
            ContextCompat.getMainExecutor(this)
        ) { event ->

            when (event) {
                is VideoRecordEvent.Start -> {
                    recordingNow = true
                    status.text = "● ĐANG QUAY"
                }

                is VideoRecordEvent.Finalize -> {
                    recordingNow = false

                    if (!event.hasError()) {
                        val uri = saveVideo(file)

                        runOnUiThread {
                            if (uri != null) {
                                toast("Đã lưu video.")
                            } else {
                                toast("Không lưu được video.")
                            }
                            status.text = "Đã hoàn tất video"
                        }
                    } else {
                        file.delete()
                        runOnUiThread {
                            toast("Lỗi quay video: ${event.error}")
                        }
                    }

                    recording = null
                }
            }
        }
    }

    private fun saveVideo(file: File): Uri? {
        return try {
            val values = ContentValues().apply {
                put(
                    MediaStore.Video.Media.DISPLAY_NAME,
                    file.name
                )
                put(
                    MediaStore.Video.Media.MIME_TYPE,
                    "video/mp4"
                )

                if (Build.VERSION.SDK_INT >= 29) {
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "Movies/CART3R CAM"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }

            val uri = contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: return null

            contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }

            if (Build.VERSION.SDK_INT >= 29) {
                val done = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                contentResolver.update(uri, done, null, null)
            }

            file.delete()
            uri

        } catch (_: Exception) {
            null
        }
    }

    // --------------------------------------------------
    // PANEL / GALLERY / UTILS
    // --------------------------------------------------

    private fun showAiInfo() {
        toast(
            "AI framing thời gian thực chưa được tích hợp trong bản này."
        )
    }

    private fun showPanel(title: String) {
        panel?.let { root.removeView(it) }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xEE171717.toInt())
        }

        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(
            text(title, 15, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        header.addView(
            button("ĐÓNG") {
                root.removeView(box)
                panel = null
            }
        )

        box.addView(header)
        panel = box

        val params = FrameLayout.LayoutParams(
            -1, -2, Gravity.BOTTOM
        )
        params.setMargins(dp(8), 0, dp(8), dp(150))

        root.addView(box, params)
    }

    private fun openGallery() {
        try {
            val intent = if (recentUri != null) {
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW
                ).apply {
                    setDataAndType(recentUri, "image/*")
                    addFlags(
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            } else {
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                )
            }

            startActivity(intent)
        } catch (_: Exception) {
            toast("Không tìm thấy ứng dụng thư viện.")
        }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)

            window.insetsController?.let {
                it.hide(
                    WindowInsets.Type.statusBars() or
                        WindowInsets.Type.navigationBars()
                )
                it.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    private fun timestamp(): String =
        SimpleDateFormat(
            "yyyyMMdd_HHmmss",
            Locale.US
        ).format(Date())

    private fun text(
        value: String,
        size: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL

        if (bold) {
            setTypeface(
                typeface,
                android.graphics.Typeface.BOLD
            )
        }
    }

    private fun button(
        label: String,
        action: () -> Unit
    ) = Button(this).apply {
        text = label
        textSize = 10f
        isAllCaps = false
        setTextColor(Color.WHITE)
        backgroundTintList =
            android.content.res.ColorStateList.valueOf(
                0xFF343434.toInt()
            )
        setPadding(dp(5), dp(2), dp(5), dp(2))
        setOnClickListener { action() }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun dp(value: Float): Float =
        value * resources.displayMetrics.density

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        try {
            recording?.stop()
            provider?.unbindAll()
            cameraExecutor.shutdown()
        } catch (_: Exception) {}

        super.onDestroy()
    }
}
