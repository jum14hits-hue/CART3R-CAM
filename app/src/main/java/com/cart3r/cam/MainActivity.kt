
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
import androidx.camera.core.FocusMeteringAction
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
import java.util.concurrent.TimeUnit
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
    private var selectedVideoQuality: Quality = Quality.FHD
    private var audioEnabled = true
    private var currentStyle = "Tự nhiên"
    private var focusLocked = false
    private var wasPinching = false

    private var currentZoom = 1f
    private var minZoom = 1f
    private var maxZoom = 5f

    private var exposureValue = 0
    private var saturationValue = 100
    private var contrastValue = 100
    private var whiteBalanceWarmth = 0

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

        val controls = button("Pro / Video")
        controls.setOnClickListener {
            if (currentMode == "Video") showVideoPanel() else showProPanel()
        }

        val settings = button("Styles")
        settings.setOnClickListener { showColorPanel() }

        bottom.addView(gallery, weightParams())
        bottom.addView(controls, weightParams())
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
                            selectedVideoQuality,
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
            if (detector.isInProgress || event.pointerCount > 1) {
                wasPinching = true
            }
            if (event.action == MotionEvent.ACTION_UP) {
                if (!wasPinching && event.pointerCount == 1) {
                    focusAt(event.x, event.y)
                }
                wasPinching = false
            } else if (event.action == MotionEvent.ACTION_CANCEL) {
                wasPinching = false
            }
            true
        }
    }

    private fun focusAt(x: Float, y: Float) {
        val activeCamera = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val actionBuilder = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
        if (focusLocked) actionBuilder.disableAutoCancel()
        else actionBuilder.setAutoCancelDuration(4, TimeUnit.SECONDS)
        val action = actionBuilder.build()

        activeCamera.cameraControl.startFocusAndMetering(action)
            .addListener({
                runOnUiThread {
                    guideOverlay.showFocusPoint(x, y)
                    statusText.text = "ĐÃ LẤY NÉT / ĐO SÁNG"
                }
            }, ContextCompat.getMainExecutor(this))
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

        statusText.text = when (mode) {
            "Pro" -> "PRO · CHẠM ĐỂ LẤY NÉT / ĐO SÁNG"
            "Video" -> "VIDEO · ${selectedVideoQualityLabel()}"
            else -> "CAMERA SẴN SÀNG"
        }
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

        if (audioGranted && audioEnabled) {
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
                            val left = (box.left / imageWidth).coerceIn(0f, 1f)
                            val top = (box.top / imageHeight).coerceIn(0f, 1f)
                            val right = (box.right / imageWidth).coerceIn(0f, 1f)
                            val bottom = (box.bottom / imageHeight).coerceIn(0f, 1f)
                            guideOverlay.setDetectedBox(left, top, right, bottom)
                            guideOverlay.updateCompositionHint(
                                (left + right) / 2f,
                                (top + bottom) / 2f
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
        val panel = createPanel("CART3R STYLES PAD")
        val presets = listOf(
            "Tự nhiên", "Vivid", "Film", "Cinematic", "ARRI 2049",
            "Kodak Gold", "Kodak Portra", "Kodak Ektar", "Portra 400",
            "Leica", "Hasselblad (Oppo)", "Zeiss (Vivo)", "Fuji Chrome",
            "Fuji Velvia", "OMaster Fairy Tale", "Teal & Orange", "Pastel",
            "Moody", "Vintage", "B&W", "Warm", "Cool"
        )

        val presetGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        presets.chunked(3).forEach { rowNames ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowNames.forEach { preset ->
                val b = button(preset)
                b.textSize = 10f
                b.setOnClickListener {
                    applyStyle(preset)
                    message("Đã chọn style: $preset")
                }
                row.addView(b, weightParams())
            }
            while (row.childCount < 3) row.addView(View(this), weightParams())
            presetGrid.addView(row)
        }
        panel.addView(presetGrid)

        addColorSlider(panel, "Tương phản", 50, 170, contrastValue) {
            contrastValue = it; updateColorEffect()
        }
        addColorSlider(panel, "Bão hòa", 0, 200, saturationValue) {
            saturationValue = it; updateColorEffect()
        }
        addColorSlider(panel, "Phơi sáng mô phỏng", -100, 100, exposureValue) {
            exposureValue = it; updateColorEffect()
        }
        addColorSlider(panel, "Ấm / lạnh", -100, 100, whiteBalanceWarmth) {
            whiteBalanceWarmth = it; updateColorEffect()
        }
        addPanelClose(panel)
    }

    private fun applyStyle(name: String) {
        currentStyle = name
        val values = when (name) {
            "Vivid" -> intArrayOf(118, 155, 5, 4)
            "Film" -> intArrayOf(108, 88, -3, 8)
            "Cinematic" -> intArrayOf(120, 112, -2, -8)
            "ARRI 2049" -> intArrayOf(112, 108, 1, -5)
            "Kodak Gold" -> intArrayOf(112, 128, 4, 22)
            "Kodak Portra" -> intArrayOf(105, 112, 2, 14)
            "Kodak Ektar" -> intArrayOf(120, 150, 2, 12)
            "Portra 400" -> intArrayOf(105, 108, 1, 16)
            "Leica" -> intArrayOf(120, 120, 1, 2)
            "Hasselblad (Oppo)" -> intArrayOf(112, 124, 2, 8)
            "Zeiss (Vivo)" -> intArrayOf(120, 132, 1, -6)
            "Fuji Chrome" -> intArrayOf(115, 100, -1, -4)
            "Fuji Velvia" -> intArrayOf(118, 165, 1, -2)
            "OMaster Fairy Tale" -> intArrayOf(108, 135, 5, 20)
            "Teal & Orange" -> intArrayOf(125, 130, -1, -12)
            "Pastel" -> intArrayOf(95, 88, 5, 12)
            "Moody" -> intArrayOf(125, 85, -7, -12)
            "Vintage" -> intArrayOf(105, 92, -3, 18)
            "B&W" -> intArrayOf(115, 0, 0, 0)
            "Warm" -> intArrayOf(108, 115, 3, 28)
            "Cool" -> intArrayOf(110, 108, 0, -25)
            else -> intArrayOf(100, 100, 0, 0)
        }
        contrastValue = values[0]
        saturationValue = values[1]
        exposureValue = values[2]
        whiteBalanceWarmth = values[3]
        updateColorEffect()
    }

    private fun createPanel(titleText: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(15, 19, 30))
            addView(text(titleText, 17f))
        }
    }

    private fun addPanelClose(panel: LinearLayout) {
        val close = button("ĐÓNG")
        close.setOnClickListener { root.removeView(panel) }
        panel.addView(close)
        root.addView(panel, LinearLayout.LayoutParams(-1, -2))
    }

    private fun selectedVideoQualityLabel(): String = when (selectedVideoQuality) {
        Quality.UHD -> "4K"
        Quality.FHD -> "1080p"
        Quality.HD -> "720p"
        else -> "SD"
    }

    private fun showProPanel() {
        val panel = createPanel("CART3R PRO · AF / AE")
        panel.addView(text("Chạm trực tiếp lên khung hình để lấy nét và đo sáng tại điểm đó.", 12f, Color.LTGRAY))
        val exposureState = camera?.cameraInfo?.exposureState
        val range = exposureState?.exposureCompensationRange
        if (range != null && !range.isEmpty()) {
            val current = exposureState.exposureCompensationIndex
            addColorSlider(panel, "EV · bù sáng", range.lower, range.upper, current) { value ->
                camera?.cameraControl?.setExposureCompensationIndex(value)
                statusText.text = "PRO · EV ${value}"
            }
        } else {
            panel.addView(text("Thiết bị không cung cấp điều chỉnh EV qua CameraX.", 12f, Color.LTGRAY))
        }
        val lockButton = button(if (focusLocked) "AF / AE: ĐANG KHÓA" else "AF / AE: TỰ ĐỘNG")
        lockButton.setOnClickListener {
            focusLocked = !focusLocked
            lockButton.text = if (focusLocked) "AF / AE: ĐANG KHÓA" else "AF / AE: TỰ ĐỘNG"
            focusAt(previewView.width / 2f, previewView.height / 2f)
        }
        panel.addView(lockButton)

        val refocus = button("LẤY NÉT / ĐO SÁNG LẠI")
        refocus.setOnClickListener {
            focusLocked = false
            focusAt(previewView.width / 2f, previewView.height / 2f)
        }
        panel.addView(refocus)
        panel.addView(text("ISO và tốc độ màn trập thủ công cần điều khiển Camera2 riêng và còn tùy phần cứng; bản này chưa giả lập hai thông số đó.", 11f, Color.LTGRAY))
        addPanelClose(panel)
    }

    private fun showVideoPanel() {
        val panel = createPanel("CART3R VIDEO SETTINGS")
        panel.addView(text("Độ phân giải quay", 13f))
        val qualities = listOf("4K" to Quality.UHD, "1080p" to Quality.FHD, "720p" to Quality.HD, "SD" to Quality.SD)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        qualities.forEach { (label, quality) ->
            val b = button(label)
            b.setOnClickListener {
                selectedVideoQuality = quality
                if (currentMode == "Video" && !isRecording) bindCamera()
                statusText.text = "VIDEO · ${selectedVideoQualityLabel()} (nếu được hỗ trợ)"
            }
            row.addView(b, weightParams())
        }
        panel.addView(row)
        val audio = button(if (audioEnabled) "Âm thanh: BẬT" else "Âm thanh: TẮT")
        audio.setOnClickListener {
            audioEnabled = !audioEnabled
            audio.text = if (audioEnabled) "Âm thanh: BẬT" else "Âm thanh: TẮT"
        }
        panel.addView(audio)
        panel.addView(text("FPS phụ thuộc cấu hình camera/encoder mà máy công bố; ứng dụng chưa ép FPS không được hỗ trợ.", 11f, Color.LTGRAY))
        addPanelClose(panel)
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

        val warm = whiteBalanceWarmth * 0.45f
        val contrastMatrix = android.graphics.ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness + warm,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness - warm,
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
        // Ưu tiên ứng dụng Thư viện mặc định của Xiaomi/POCO, không ép mở Google Photos.
        try {
            val miGallery = packageManager.getLaunchIntentForPackage("com.miui.gallery")
            if (miGallery != null) {
                startActivity(miGallery)
                return
            }

            val galleryIntent = android.content.Intent.makeMainSelectorActivity(
                android.content.Intent.ACTION_MAIN,
                android.content.Intent.CATEGORY_APP_GALLERY
            )
            if (galleryIntent.resolveActivity(packageManager) != null) {
                startActivity(galleryIntent)
                return
            }

            message("Máy không tìm thấy ứng dụng Thư viện hệ thống")
        } catch (_: Exception) {
            message("Không thể mở Thư viện hệ thống")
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
        private var focusX: Float? = null
        private var focusY: Float? = null
        private var compositionHint: String = "Đang tìm chủ thể..."

        fun showFocusPoint(x: Float, y: Float) {
            focusX = x
            focusY = y
            invalidate()
        }

        fun updateCompositionHint(centerX: Float, centerY: Float) {
            val horizontal = when {
                centerX < 0.40f -> "LIA TRÁI"
                centerX > 0.60f -> "LIA PHẢI"
                else -> "GIỮ NGANG"
            }
            val vertical = when {
                centerY < 0.38f -> "HẠ MÁY"
                centerY > 0.62f -> "NÂNG MÁY"
                else -> "GIỮ ĐỘ CAO"
            }
            compositionHint = if (horizontal == "GIỮ NGANG" && vertical == "GIỮ ĐỘ CAO")
                "BỐ CỤC ỔN · GIỮ MÁY"
            else "$horizontal · $vertical"
            invalidate()
        }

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
            compositionHint = "Đang tìm chủ thể..."
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val fx = focusX
            val fy = focusY
            if (fx != null && fy != null) {
                val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.YELLOW
                    style = Paint.Style.STROKE
                    strokeWidth = dp(2).toFloat()
                }
                canvas.drawCircle(fx, fy, dp(24).toFloat(), focusPaint)
                focusX = null
                focusY = null
            }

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
                val hintBackground = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(190, 0, 0, 0)
                    style = Paint.Style.FILL
                }
                val hintY = height - dp(16).toFloat()
                canvas.drawRoundRect(RectF(dp(8).toFloat(), hintY - dp(30), width - dp(8).toFloat(), hintY + dp(8)), dp(8).toFloat(), dp(8).toFloat(), hintBackground)
                canvas.drawText(compositionHint, dp(18).toFloat(), hintY, textPaint)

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
                    "Đang tìm chủ thể · lia chậm",
                    centerX - dp(90),
                    centerY + size + dp(25),
                    textPaint
                )
            }
        }
    }
}
