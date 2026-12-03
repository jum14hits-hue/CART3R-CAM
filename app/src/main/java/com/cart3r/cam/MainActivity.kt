
package com.cart3r.cam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var root: LinearLayout
    private lateinit var previewFrame: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var guideOverlay: GuideOverlay

    private lateinit var modeRow: LinearLayout
    private lateinit var zoomRow: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var shutter: Button
    private lateinit var aiButton: Button
    private lateinit var nightButton: Button
    private lateinit var zoomSlider: SeekBar

    private lateinit var cameraExecutor: ExecutorService

    private var provider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var camera: Camera? = null

    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var imageAnalysis: ImageAnalysis? = null

    private var lensFacing = CameraSelector.LENS_FACING_BACK

    private var currentMode = "Ảnh"
    private var nightEnabled = false
    private var aiEnabled = false
    private var flashEnabled = false
    private var isRecording = false

    private var currentZoom = 1f
    private var minZoom = 1f
    private var maxZoom = 5f

    private var exposureValue = 0
    private var saturationValue = 100
    private var contrastValue = 100

    private val detector by lazy {
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(
                ObjectDetectorOptions.STREAM_MODE
            )
            .enableMultipleObjects()
            .build()

        ObjectDetection.getClient(options)
    }

    private val permissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result ->

            if (result[Manifest.permission.CAMERA] == true) {
                startCamera()
            } else {
                message("Cần quyền camera để sử dụng CART3R CAM")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()

        buildInterface()

        // Chỉ ẩn thanh hệ thống sau khi Activity đã gắn giao diện.
        window.decorView.post {
            hideSystemBars()
        }

        val permissions = mutableListOf(
            Manifest.permission.CAMERA
        )

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permissions.add(Manifest.permission.RECORD_AUDIO)
        }

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(
                permissions.toTypedArray()
            )
        }
    }

    private fun hideSystemBars() {
        // Không để lỗi điều khiển system bars làm ứng dụng văng khi mở.
        try {
            val decorView = window.decorView

            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val controller = window.insetsController

                if (controller != null) {
                    controller.hide(
                        WindowInsets.Type.statusBars() or
                            WindowInsets.Type.navigationBars()
                    )
                    controller.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    @Suppress("DEPRECATION")
                    decorView.systemUiVisibility =
                        View.SYSTEM_UI_FLAG_FULLSCREEN or
                            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                }
            } else {
                @Suppress("DEPRECATION")
                decorView.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
        } catch (_: Exception) {
            // Giữ ứng dụng hoạt động ngay cả khi thiết bị không hỗ trợ ẩn system bars.
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::root.isInitialized) {
            window.decorView.post { hideSystemBars() }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun text(
        value: String,
        size: Float = 14f,
        color: Int = Color.WHITE
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
    }

    private fun button(value: String) =
        Button(this).apply {
            text = value
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(25, 29, 43))
        }

    private fun buildInterface() {

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(8))
            setBackgroundColor(Color.rgb(5, 7, 13))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        top.addView(
            text("CART3R CAM", 21f),
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        statusText = text("Đang khởi tạo camera", 11f, Color.LTGRAY)

        top.addView(
            statusText,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        root.addView(top)

        previewFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        previewView = PreviewView(this).apply {
            implementationMode =
                PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }

        previewFrame.addView(
            previewView,
            FrameLayout.LayoutParams(
                -1,
                -1
            )
        )

        guideOverlay = GuideOverlay()

        previewFrame.addView(
            guideOverlay,
            FrameLayout.LayoutParams(-1, -1)
        )

        root.addView(
            previewFrame,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        // Quick controls

        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val flash = button("⚡")
        flash.setOnClickListener { toggleFlash() }

        nightButton = button("☾ Đêm")
        nightButton.setOnClickListener {
            nightEnabled = !nightEnabled
            bindCamera()
        }

        aiButton = button("◎ AI Khung")
        aiButton.setOnClickListener {
            aiEnabled = !aiEnabled
            guideOverlay.clearBox()
            aiButton.text =
                if (aiEnabled) "AI Khung ON"
                else "◎ AI Khung"

            bindCamera()
        }

        val switch = button("Đổi cam")
        switch.setOnClickListener { switchCamera() }

        quickRow.addView(flash, weightParams())
        quickRow.addView(nightButton, weightParams())
        quickRow.addView(aiButton, weightParams())
        quickRow.addView(switch, weightParams())

        root.addView(quickRow)

        // Zoom controls

        zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf(0.6f, 1f, 2f, 5f).forEach { value ->
            val b = button("${value}x")
            b.setOnClickListener {
                setZoom(value)
            }
            zoomRow.addView(b, weightParams())
        }

        root.addView(zoomRow)

        zoomSlider = SeekBar(this).apply {
            max = 100
            progress = 10
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        if (fromUser) {
                            val ratio = minZoom +
                                (maxZoom - minZoom) *
                                (progress / 100f)

                            setZoom(ratio)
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

        root.addView(zoomSlider)

        // Camera modes

        modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf("Đêm", "Chân dung", "Ảnh", "Video", "Pro").forEach { mode ->
    val b = button(mode)

    b.setOnClickListener {
        selectMode(mode)
    }

    modeRow.addView(b, weightParams())
        }
        
        root.addView(modeRow)

        // Shutter

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val gallery = button("Ảnh đã lưu")
        gallery.setOnClickListener {
            openGallery()
        }

        shutter = button("● CHỤP")
        shutter.textSize = 19f
        shutter.setBackgroundColor(Color.rgb(20, 100, 220))
        shutter.setOnClickListener {
            if (currentMode == "Video") {
                toggleVideo()
            } else {
                takePhoto()
            }
        }

        val settings = button("Màu")
        settings.setOnClickListener {
            showColorPanel()
        }

        bottom.addView(gallery, weightParams())
        bottom.addView(
            shutter,
            LinearLayout.LayoutParams(0, dp(58), 1.5f)
        )
        bottom.addView(settings, weightParams())

        root.addView(bottom)

        setContentView(root)

        setupPinchZoom()
    }

    private fun weightParams() =
        LinearLayout.LayoutParams(0, dp(45), 1f).apply {
            setMargins(dp(2), dp(2), dp(2), dp(2))
        }

    // CAMERA

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({

            try {
                provider = future.get()

                val p = provider ?: return@addListener

                val extFuture =
                    ExtensionsManager.getInstanceAsync(
                        this,
                        p
                    )

                extFuture.addListener({

                    try {
                        extensionsManager = extFuture.get()
                        bindCamera()
                    } catch (e: Exception) {
                        message("Không tải được tiện ích camera")
                        bindCamera()
                    }

                }, ContextCompat.getMainExecutor(this))

            } catch (e: Exception) {
                message("Không thể khởi động camera")
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun baseSelector(): CameraSelector {
        return CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()
    }

    private fun bindCamera() {

        val p = provider ?: return

        try {
            p.unbindAll()

            val base = baseSelector()
            var selector = base

            var nightAvailable = false

            val ext = extensionsManager

            if (
                nightEnabled &&
                ext != null &&
                ext.isExtensionAvailable(
                    base,
                    ExtensionMode.NIGHT
                )
            ) {
                selector =
                    ext.getExtensionEnabledCameraSelector(
                        base,
                        ExtensionMode.NIGHT
                    )

                nightAvailable = true
            }

            val preview = Preview.Builder()
                .build()
                .also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(
                    ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                )
                .setFlashMode(
                    if (flashEnabled)
                        ImageCapture.FLASH_MODE_ON
                    else
                        ImageCapture.FLASH_MODE_OFF
                )
                .build()

            val useCases = mutableListOf(
                preview,
                imageCapture!!
            )

            // Video and AI analysis are disabled in extension mode.
            if (!nightAvailable) {

                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(
                            Quality.FHD,
                            androidx.camera.video.FallbackStrategy
                                .lowerQualityOrHigherThan(
                                    Quality.SD
                                )
                        )
                    )
                    .build()

                videoCapture = VideoCapture.withOutput(recorder)

                if (currentMode == "Video") {
                    useCases.add(videoCapture!!)
                }

                if (aiEnabled) {
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(
                            ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                        )
                        .build()

                    analysis.setAnalyzer(
                        cameraExecutor,
                        FrameAnalyzer()
                    )

                    imageAnalysis = analysis
                    useCases.add(analysis)
                }
            } else {
                videoCapture = null
                imageAnalysis = null
                guideOverlay.clearBox()
            }

            camera = p.bindToLifecycle(
                this,
                selector,
                *useCases.toTypedArray()
            )

            val zoomState =
                camera?.cameraInfo?.zoomState?.value

            minZoom = zoomState?.minZoomRatio ?: 1f
            maxZoom = zoomState?.maxZoomRatio ?: 5f

            currentZoom = 1f
            setZoom(1f)

            statusText.text = when {
                nightAvailable -> "CHỤP ĐÊM"
                nightEnabled -> "Đêm mô phỏng - chất lượng cao"
                else -> "CAMERA SẴN SÀNG"
            }

            nightButton.text =
                if (nightEnabled) "☾ Đêm ON"
                else "☾ Đêm"

            updateZoomButtons()

        } catch (e: Exception) {
            message("Lỗi kết nối camera: ${e.message}")
        }
    }

    private fun switchCamera() {

        if (isRecording) {
            message("Hãy dừng quay trước khi đổi camera")
            return
        }

        lensFacing =
            if (lensFacing == CameraSelector.LENS_FACING_BACK)
                CameraSelector.LENS_FACING_FRONT
            else
                CameraSelector.LENS_FACING_BACK

        flashEnabled = false
        bindCamera()
    }

    // ZOOM

    private fun setZoom(value: Float) {

        val c = camera ?: return

        val actual = value.coerceIn(minZoom, maxZoom)

        currentZoom = actual

        c.cameraControl.setZoomRatio(actual)

        zoomSlider.progress =
            (((actual - minZoom) /
                (maxZoom - minZoom).coerceAtLeast(0.01f)) * 100)
                .toInt()

        updateZoomButtons()
    }

    private fun updateZoomButtons() {

        for (i in 0 until zoomRow.childCount) {

            val b = zoomRow.getChildAt(i) as Button

            val value = b.text.toString()
                .removeSuffix("x")
                .toFloatOrNull() ?: 1f

            b.setBackgroundColor(
                if (abs(currentZoom - value) < 0.15f)
                    Color.rgb(15, 105, 220)
                else
                    Color.rgb(25, 29, 43)
            )
        }
    }

    private fun setupPinchZoom() {

        val detector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {

                override fun onScale(
                    detector: ScaleGestureDetector
                ): Boolean {
                    setZoom(currentZoom * detector.scaleFactor)
                    return true
                }
            }
        )

        previewView.setOnTouchListener { _, event ->
            detector.onTouchEvent(event)
            true
        }
    }

    // FLASH

    private fun toggleFlash() {

        val c = camera ?: return

        if (!c.cameraInfo.hasFlashUnit()) {
            message("Camera không có flash")
            return
        }

        flashEnabled = !flashEnabled

        imageCapture?.flashMode =
            if (flashEnabled)
                ImageCapture.FLASH_MODE_ON
            else
                ImageCapture.FLASH_MODE_OFF

        message(
            if (flashEnabled) "Flash bật"
            else "Flash tắt"
        )
    }

    // MODES

    private fun selectMode(mode: String) {

        if (isRecording) {
            message("Hãy dừng quay trước")
            return
        }

        currentMode = mode

        when (mode) {
            "Đêm" -> nightEnabled = true
            else -> nightEnabled = false
        }

        shutter.text =
            if (mode == "Video") "● QUAY"
            else "● CHỤP"

        bindCamera()
    }

    // PHOTO

    private fun takePhoto() {

        val capture = imageCapture ?: run {
            message("Camera chưa sẵn sàng")
            return
        }

        shutter.isEnabled = false

        val values = ContentValues().apply {
            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                "CART3R_${System.currentTimeMillis()}.jpg"
            )
            put(
                MediaStore.MediaColumns.MIME_TYPE,
                "image/jpeg"
            )
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/CART3R CAM"
            )
        }

        val options =
            ImageCapture.OutputFileOptions.Builder(
                contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ).build()

        capture.takePicture(
            options,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(
                    result: ImageCapture.OutputFileResults
                ) {
                    shutter.isEnabled = true
                    message("Đã lưu ảnh CART3R CAM")
                }

                override fun onError(
                    exception: ImageCaptureException
                ) {
                    shutter.isEnabled = true
                    message("Chụp ảnh lỗi: ${exception.message}")
                }
            }
        )
    }

    // VIDEO

    private fun toggleVideo() {

        if (isRecording) {
            recording?.stop()
            return
        }

        val capture = videoCapture ?: run {
            message("Không thể khởi động quay video ở chế độ hiện tại")
            return
        }

        val directory = getExternalFilesDir(
            Environment.DIRECTORY_MOVIES
        ) ?: filesDir

        val file = File(
            directory,
            "CART3R_${System.currentTimeMillis()}.mp4"
        )

        val output = FileOutputOptions.Builder(file).build()

        var pending = capture.output.prepareRecording(
            this,
            output
        )

        val audioGranted =
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

        if (audioGranted) {
            pending = pending.withAudioEnabled()
        }

        recording = pending.start(
            ContextCompat.getMainExecutor(this)
        ) { event ->

            when (event) {

                is VideoRecordEvent.Start -> {
                    isRecording = true
                    shutter.text = "■ DỪNG"
                    statusText.text = "ĐANG QUAY VIDEO"
                }

                is VideoRecordEvent.Finalize -> {

                    isRecording = false
                    recording = null

                    shutter.text = "● QUAY"

                    if (!event.hasError()) {
                        saveVideoToGallery(file)
                        message("Đã quay xong video")
                    } else {
                        message("Lỗi quay video: ${event.error}")
                    }

                    statusText.text = "CAMERA SẴN SÀNG"
                }
            }
        }
    }

    private fun saveVideoToGallery(file: File) {

        try {
            val values = ContentValues().apply {
                put(
                    MediaStore.Video.Media.DISPLAY_NAME,
                    file.name
                )
                put(
                    MediaStore.Video.Media.MIME_TYPE,
                    "video/mp4"
                )
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_MOVIES + "/CART3R CAM"
                )
            }

            val uri = contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: return

            contentResolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { input ->
                    input.copyTo(output)
                }
            }

            file.delete()

        } catch (e: Exception) {
            message("Không thể lưu video vào thư viện")
        }
    }

    // AI FRAMING

    private inner class FrameAnalyzer :
        ImageAnalysis.Analyzer {

        override fun analyze(
            imageProxy: androidx.camera.core.ImageProxy
        ) {

            if (!aiEnabled) {
                imageProxy.close()
                return
            }

            val mediaImage = imageProxy.image

            if (mediaImage == null) {
                imageProxy.close()
                return
            }

            val input = InputImage.fromMediaImage(
                mediaImage,
                imageProxy.imageInfo.rotationDegrees
            )

            detector.process(input)
                .addOnSuccessListener { objects ->

                    val largest = objects.maxByOrNull {
                        it.boundingBox.width() *
                            it.boundingBox.height()
                    }

                    if (largest != null && aiEnabled) {
                        val box = largest.boundingBox

                        val imageWidth =
                            if (imageProxy.imageInfo.rotationDegrees == 90 ||
                                imageProxy.imageInfo.rotationDegrees == 270)
                                imageProxy.height.toFloat()
                            else
                                imageProxy.width.toFloat()

                        val imageHeight =
                            if (imageProxy.imageInfo.rotationDegrees == 90 ||
                                imageProxy.imageInfo.rotationDegrees == 270)
                                imageProxy.width.toFloat()
                            else
                                imageProxy.height.toFloat()

                        runOnUiThread {
                            guideOverlay.setDetectedBox(
                                box.left / imageWidth,
                                box.top / imageHeight,
                                box.right / imageWidth,
                                box.bottom / imageHeight
                            )
                        }
                    } else {
                        runOnUiThread {
                            guideOverlay.clearBox()
                        }
                    }
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }
        }
    }

    // COLOR PANEL

    private fun showColorPanel() {

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(10), dp(15), dp(10))
            setBackgroundColor(Color.rgb(15, 19, 30))
        }

        val title = text("CART3R COLOR STUDIO", 17f)
        panel.addView(title)

        val presets = listOf(
            "Tự nhiên",
            "Sống động",
            "Film",
            "Ấm",
            "Lạnh"
        )

        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        presets.forEach { preset ->

            val b = button(preset)

            b.setOnClickListener {
                when (preset) {
                    "Tự nhiên" -> {
                        contrastValue = 100
                        saturationValue = 100
                        exposureValue = 0
                    }

                    "Sống động" -> {
                        contrastValue = 115
                        saturationValue = 145
                        exposureValue = 3
                    }

                    "Film" -> {
                        contrastValue = 110
                        saturationValue = 85
                        exposureValue = -2
                    }

                    "Ấm" -> {
                        contrastValue = 105
                        saturationValue = 115
                        exposureValue = 3
                    }

                    "Lạnh" -> {
                        contrastValue = 110
                        saturationValue = 105
                        exposureValue = 0
                    }
                }

                updateColorEffect()
            }

            presetRow.addView(b, weightParams())
        }

        panel.addView(presetRow)

        addColorSlider(
            panel,
            "Độ tương phản",
            50,
            150,
            contrastValue
        ) {
            contrastValue = it
            updateColorEffect()
        }

        addColorSlider(
            panel,
            "Độ bão hòa",
            0,
            200,
            saturationValue
        ) {
            saturationValue = it
            updateColorEffect()
        }

        addColorSlider(
            panel,
            "Phơi sáng",
            -100,
            100,
            exposureValue
        ) {
            exposureValue = it
            updateColorEffect()
        }

        val close = button("ĐÓNG")
        close.setOnClickListener {
            root.removeView(panel)
        }

        panel.addView(close)

        root.addView(
            panel,
            LinearLayout.LayoutParams(
                -1,
                -2
            )
        )
    }

    private fun addColorSlider(
        panel: LinearLayout,
        label: String,
        minimum: Int,
        maximum: Int,
        initial: Int,
        changed: (Int) -> Unit
    ) {

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        row.addView(text(label, 12f))

        val slider = SeekBar(this).apply {
            max = maximum - minimum
            progress = initial - minimum
        }

        slider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {

                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    changed(progress + minimum)
                }

                override fun onStartTrackingTouch(
                    seekBar: SeekBar?
                ) {}

                override fun onStopTrackingTouch(
                    seekBar: SeekBar?
                ) {}
            }
        )

        row.addView(slider)
        panel.addView(row)
    }

    private fun updateColorEffect() {

        if (android.os.Build.VERSION.SDK_INT < 31) {
            return
        }

        val saturation = saturationValue / 100f
        val contrast = contrastValue / 100f
        val brightness = exposureValue * 0.4f

        val matrix = android.graphics.ColorMatrix()

        matrix.setSaturation(saturation)

        val contrastMatrix = android.graphics.ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )

        matrix.postConcat(contrastMatrix)

        previewView.setRenderEffect(
            RenderEffect.createColorFilterEffect(
                android.graphics.ColorMatrixColorFilter(matrix)
            )
        )
    }

    // GALLERY

    private fun openGallery() {

        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW
        )

        intent.type = "image/*"

        try {
            startActivity(
                android.content.Intent.createChooser(
                    intent,
                    "Mở thư viện ảnh"
                )
            )
        } catch (e: Exception) {
            message("Không tìm thấy ứng dụng thư viện")
        }
    }

    private fun message(value: String) {
        Toast.makeText(
            this,
            value,
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onDestroy() {
        super.onDestroy()

        recording?.stop()

        cameraExecutor.shutdown()

        detector.close()
    }

    // AI GUIDE OVERLAY

    private inner class GuideOverlay :
        View(this@MainActivity) {

        private val paint = Paint(
            Paint.ANTI_ALIAS_FLAG
        ).apply {
            color = Color.rgb(0, 190, 255)
            strokeWidth = dp(2).toFloat()
            style = Paint.Style.STROKE
        }

        private val textPaint = Paint(
            Paint.ANTI_ALIAS_FLAG
        ).apply {
            color = Color.WHITE
            textSize = dp(13).toFloat()
            style = Paint.Style.FILL
        }

        private var detectedBox: RectF? = null

        fun setDetectedBox(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float
        ) {
            detectedBox = RectF(
                left * width,
                top * height,
                right * width,
                bottom * height
            )

            invalidate()
        }

        fun clearBox() {
            detectedBox = null
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            if (!aiEnabled) return

            val box = detectedBox

            if (box != null) {

                canvas.drawRoundRect(
                    box,
                    dp(12).toFloat(),
                    dp(12).toFloat(),
                    paint
                )

                canvas.drawText(
                    "AI SUBJECT",
                    box.left,
                    (box.top - dp(10)).coerceAtLeast(dp(20).toFloat()),
                    textPaint
                )

            } else {

                val centerX = width / 2f
                val centerY = height / 2f

                val size = dp(110).toFloat()

                val guide = RectF(
                    centerX - size,
                    centerY - size,
                    centerX + size,
                    centerY + size
                )

                canvas.drawRoundRect(
                    guide,
                    dp(15).toFloat(),
                    dp(15).toFloat(),
                    paint
                )

                canvas.drawText(
                    "Đang tìm chủ thể...",
                    centerX - dp(60),
                    centerY + size + dp(25),
                    textPaint
                )
            }
        }
    }
}
