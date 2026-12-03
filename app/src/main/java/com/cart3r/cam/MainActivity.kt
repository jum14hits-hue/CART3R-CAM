package com.cart3r.cam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var root: LinearLayout
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var permissionLauncher: ActivityResultLauncher<String>

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null

    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var flashEnabled = false
    private var gridEnabled = false
    private var colorPanelVisible = false

    private var exposureValue = 0
    private var contrastValue = 100
    private var saturationValue = 100
    private var warmthValue = 0
    private var vignetteValue = 0

    private lateinit var zoomRow: LinearLayout
    private lateinit var colorPanel: LinearLayout
    private lateinit var captureButton: Button
    private lateinit var flashButton: Button
    private lateinit var gridButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()

        permissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                startCamera()
            } else {
                Toast.makeText(
                    this,
                    "Cần quyền camera để sử dụng ứng dụng",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
buildUi()

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val appTitle = TextView(this).apply {
            text = "CART3R CAM"
            textSize = 21f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        statusText = TextView(this).apply {
            text = "Đang khởi tạo camera..."
            textSize = 11f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }

        topBar.addView(
            appTitle,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )
        topBar.addView(
            statusText,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )
        root.addView(topBar)

        val previewFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }

        previewFrame.addView(
            previewView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        root.addView(
            previewFrame,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf("0.6x", "1x", "2x", "5x").forEach { label ->
            val button = makeButton(label)
            button.setOnClickListener {
                setZoom(label.removeSuffix("x").toFloat())
            }
            zoomRow.addView(
                button,
                LinearLayout.LayoutParams(0, dp(44), 1f)
            )
        }
        root.addView(zoomRow)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        flashButton = makeButton("Flash OFF")
        flashButton.setOnClickListener { toggleFlash() }

        gridButton = makeButton("Lưới OFF")
gridButton.setOnClickListener { toggleGrid() }

        val switchButton = makeButton("Đổi cam")
        switchButton.setOnClickListener { switchCamera() }

        actionRow.addView(flashButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        actionRow.addView(gridButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        actionRow.addView(switchButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(actionRow)

        colorPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        root.addView(colorPanel)

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val studioButton = makeButton("COLOR STUDIO")
        studioButton.setOnClickListener { toggleColorPanel() }

        captureButton = makeButton("● CHỤP ẢNH").apply {
            textSize = 17f
            setTextColor(Color.WHITE)
        }
        captureButton.setOnClickListener { capturePhoto() }

        bottomRow.addView(
            studioButton,
            LinearLayout.LayoutParams(0, dp(58), 1f)
        )
        bottomRow.addView(
            captureButton,
            LinearLayout.LayoutParams(0, dp(58), 1.4f)
        )
        root.addView(bottomRow)

        setContentView(root)
    }

    private fun makeButton(label: String): Button {
        return Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(38, 38, 38))
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            try {
                cameraProvider = future.get()
                bindCamera()
            } catch (e: Exception) {
                statusText.text = "Không thể khởi động camera"
                Toast.makeText(this, e.message ?: "Lỗi camera", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return

        val selector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        try {
            provider.unbindAll()

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(
                    if (flashEnabled && lensFacing == CameraSelector.LENS_FACING_BACK)
                        ImageCapture.FLASH_MODE_ON
                    else
                        ImageCapture.FLASH_MODE_OFF
                )
                .build()

            camera = provider.bindToLifecycle(
                this,
                selector,
                preview,
                imageCapture
            )

            statusText.text =
                if (lensFacing == CameraSelector.LENS_FACING_BACK)
                    "CAMERA SAU"
                else
                    "CAMERA TRƯỚC"

            updateZoomButtons()
        } catch (e: Exception) {
            statusText.text = "Camera không hỗ trợ"
            Toast.makeText(
                this,
                e.message ?: "Không thể kết nối camera",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun switchCamera() {
        lensFacing =
            if (lensFacing == CameraSelector.LENS_FACING_BACK)
                CameraSelector.LENS_FACING_FRONT
            else
                CameraSelector.LENS_FACING_BACK

        flashEnabled = false
        flashButton.text = "Flash OFF"
        bindCamera()
    }

    private fun setZoom(requestedZoom: Float) {
        val currentCamera = camera ?: return
        val zoomState = currentCamera.cameraInfo.zoomState.value ?: return

        val actualZoom = requestedZoom.coerceIn(
            zoomState.minZoomRatio,
            zoomState.maxZoomRatio
        )

        currentCamera.cameraControl.setZoomRatio(actualZoom)
        updateZoomButtons()
    }

    private fun updateZoomButtons() {
        val currentCamera = camera ?: return
        val zoom = currentCamera.cameraInfo.zoomState.value?.zoomRatio ?: 1f

        for (i in 0 until zoomRow.childCount) {
            val button = zoomRow.getChildAt(i) as? Button ?: continue
            val value = button.text.toString()
.removeSuffix("x")
                .toFloatOrNull() ?: continue

            button.setBackgroundColor(
                if (kotlin.math.abs(zoom - value) < 0.15f)
                    Color.rgb(0, 125, 220)
                else
                    Color.rgb(38, 38, 38)
            )
        }

        currentCamera.cameraInfo.zoomState.observe(this) {
            updateZoomButtons()
        }
    }

    private fun toggleFlash() {
        flashEnabled = !flashEnabled

        flashButton.text =
            if (flashEnabled) "Flash ON" else "Flash OFF"

        imageCapture?.flashMode =
            if (flashEnabled && lensFacing == CameraSelector.LENS_FACING_BACK)
                ImageCapture.FLASH_MODE_ON
            else
                ImageCapture.FLASH_MODE_OFF
    }

    private fun toggleGrid() {
        gridEnabled = !gridEnabled
        gridButton.text = if (gridEnabled) "Lưới ON" else "Lưới OFF"
        previewView.overlay.clear()

        if (gridEnabled) {
            previewView.overlay.add(
                GridOverlay(this)
            )
        }
    }
    private fun toggleColorPanel() {
        colorPanelVisible = !colorPanelVisible
        colorPanel.visibility =
            if (colorPanelVisible) View.VISIBLE else View.GONE

        if (colorPanelVisible && colorPanel.childCount == 0) {
            buildColorPanel()
        }
    }

    private fun buildColorPanel() {
        colorPanel.removeAllViews()

        val heading = TextView(this).apply {
            text = "COLOR STUDIO"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        colorPanel.addView(heading)

        val styles = listOf(
            "Standard",
            "Rich Contrast",
            "Vibrant",
            "Warm",
            "Cool"
        )

        val styleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        styles.forEach { style ->
            val button = makeButton(style)
            button.textSize = 9f
            button.setOnClickListener {
                applyColorStyle(style)
            }
            styleRow.addView(
                button,
                LinearLayout.LayoutParams(0, dp(42), 1f)
            )
        }
        colorPanel.addView(styleRow)

        addColorSlider("Exposure", -100, 100, exposureValue) {
            exposureValue = it
            updateColorEffect()
        }

        addColorSlider("Contrast", 50, 200, contrastValue) {
            contrastValue = it
            updateColorEffect()
        }

        addColorSlider("Saturation", 0, 200, saturationValue) {
            saturationValue = it
            updateColorEffect()
        }

        addColorSlider("Warmth", -100, 100, warmthValue) {
            warmthValue = it
            updateColorEffect()
        }

        addColorSlider("Vignette", 0, 100, vignetteValue) {
            vignetteValue = it
        }
    }

    private fun addColorSlider(
        label: String,
        minimum: Int,
        maximum: Int,
        initial: Int,
        changed: (Int) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val title = TextView(this).apply {
            text = "$label: $initial"
            textSize = 11f
            setTextColor(Color.WHITE)
        }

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
                    val value = progress + minimum
                    title.text = "$label: $value"
                    changed(value)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }
        )

        row.addView(title)
        row.addView(slider)
        colorPanel.addView(row)
    }

    private fun applyColorStyle(style: String) {
        when (style) {
            "Standard" -> {
                contrastValue = 100
                saturationValue = 100
                warmthValue = 0
                exposureValue = 0
            }

            "Rich Contrast" -> {
                contrastValue = 135
                saturationValue = 110
                warmthValue = 0
                exposureValue = -5
            }

            "Vibrant" -> {
                contrastValue = 115
                saturationValue = 155
                warmthValue = 5
                exposureValue = 3
            }

            "Warm" -> {
                contrastValue = 105
                saturationValue = 115
                warmthValue = 35
                exposureValue = 3
            }

            "Cool" -> {
                contrastValue = 110
                saturationValue = 105
                warmthValue = -35
                exposureValue = 0
            }
        }

        buildColorPanel()
        updateColorEffect()
    }

    private fun createColorMatrix(): ColorMatrix {
        val matrix = ColorMatrix()

        matrix.setSaturation(saturationValue / 100f)

        val contrast = contrastValue / 100f
        val brightness = exposureValue * 2.55f

        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )

        matrix.postConcat(contrastMatrix)

        val warmth = warmthValue * 0.45f
        val warmthMatrix = ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, warmth,
                0f, 1f, 0f, 0f, warmth * 0.15f,
                0f, 0f, 1f, 0f, -warmth,
                0f, 0f, 0f, 1f, 0f
            )
        )

        matrix.postConcat(warmthMatrix)
        return matrix
    }

    private fun updateColorEffect() {
        val matrix = createColorMatrix()
        val filter = ColorMatrixColorFilter(matrix)

        previewView.setLayerType(
            View.LAYER_TYPE_HARDWARE,
            Paint().apply { colorFilter = filter }
        )

        previewView.setColorFilterCompat(filter)
    }
private fun applyColorToBitmap(
        source: Bitmap,
        matrix: ColorMatrix
    ): Bitmap {
        val output = Bitmap.createBitmap(
            source.width,
            source.height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = android.graphics.Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(matrix)

        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    private fun saveBitmap(bitmap: Bitmap): Boolean {
        val values = ContentValues().apply {
            put(
                MediaStore.Images.Media.DISPLAY_NAME,
                "CART3R_${System.currentTimeMillis()}.jpg"
            )
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/CART3R CAM"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ) ?: return false

        return try {
            contentResolver.openOutputStream(uri)?.use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 98, stream)) {
                    throw Exception("Không ghi được ảnh")
                }
            } ?: throw Exception("Không mở được file")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            }

            true
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            false
        }
    }

    private fun openGallery() {
        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW
        ).apply {
            type = "image/*"
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Không tìm thấy ứng dụng thư viện",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun updateColorEffectCompat() {
        updateColorEffect()
    }

    private fun android.view.View.setColorFilterCompat(
        filter: ColorMatrixColorFilter
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(
                android.graphics.RenderEffect.createColorFilterEffect(filter)
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }
private fun capturePhoto() {
        val capture = imageCapture ?: run {
            Toast.makeText(this, "Camera chưa sẵn sàng", Toast.LENGTH_SHORT).show()
            return
        }

        captureButton.isEnabled = false

        val output = ImageCapture.OutputFileOptions.Builder(
            createOutputFile()
        ).build()

        val savedMatrix = createColorMatrix().array.copyOf()

        capture.takePicture(
            output,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(
                    outputFileResults: ImageCapture.OutputFileResults
                ) {
                    val file = output.file

                    try {
                        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                            ?: throw Exception("Không đọc được ảnh")

                        val processed = applyColorToBitmap(
                            bitmap,
                            ColorMatrix(savedMatrix)
                        )

                        val saved = saveBitmap(processed)

                        bitmap.recycle()
                        processed.recycle()
                        file.delete()

                        runOnUiThread {
                            captureButton.isEnabled = true
                            Toast.makeText(
                                this@MainActivity,
                                if (saved) "Đã lưu ảnh CART3R CAM"
                                else "Không thể lưu ảnh",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            captureButton.isEnabled = true
                            Toast.makeText(
                                this@MainActivity,
                                "Lỗi xử lý ảnh: ${e.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    runOnUiThread {
                        captureButton.isEnabled = true
                        Toast.makeText(
                            this@MainActivity,
                            "Chụp ảnh thất bại: ${exception.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    private fun createOutputFile(): File {
        val directory = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: filesDir

        if (!directory.exists()) {
            directory.mkdirs()
        }

        return File(
            directory,
            "CART3R_${System.currentTimeMillis()}.jpg"
        )
    }
private inner class GridOverlay(
        context: android.content.Context
    ) : View(context) {

        private val gridPaint = Paint().apply {
            color = Color.WHITE
            alpha = 150
            strokeWidth = dp(1).toFloat()
            style = Paint.Style.STROKE
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)

            val thirdWidth = width / 3f
            val thirdHeight = height / 3f

            canvas.drawLine(
                thirdWidth, 0f,
                thirdWidth, height.toFloat(),
                gridPaint
            )
            canvas.drawLine(
                thirdWidth * 2f, 0f,
                thirdWidth * 2f, height.toFloat(),
                gridPaint
            )
            canvas.drawLine(
                0f, thirdHeight,
                width.toFloat(), thirdHeight,
                gridPaint
            )
            canvas.drawLine(
                0f, thirdHeight * 2f,
                width.toFloat(), thirdHeight * 2f,
                gridPaint
            )
        }
    }
}
