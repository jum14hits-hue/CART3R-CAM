
package com.cart3r.cam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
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
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var cameraContainer: FrameLayout
    private lateinit var cameraExecutor: ExecutorService

    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null

    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var flashEnabled = false
    private var gridEnabled = true
    private var colorPanelVisible = false
    private var timerSeconds = 0

    private var brightness = 1f
    private var contrast = 1f
    private var saturation = 1f
    private var warmth = 0f

    private lateinit var zoomButtons: List<Button>
    private lateinit var gridOverlay: GridOverlay
    private lateinit var statusText: TextView
    private lateinit var colorPanel: LinearLayout

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else Toast.makeText(this, "Cần quyền camera để sử dụng ứng dụng.", Toast.LENGTH_LONG).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()
        buildInterface()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(12), dp(8), dp(12), dp(10))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val appTitle = TextView(this).apply {
            text = "CART3R CAM"
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        statusText = TextView(this).apply {
            text = "CAMERA"
            textSize = 11f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }

        header.addView(appTitle, LinearLayout.LayoutParams(0, dp(48), 1f))
        header.addView(statusText)

        cameraContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(18, 18, 18))
        }

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }

        gridOverlay = GridOverlay(this)
        cameraContainer.addView(
            previewView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        cameraContainer.addView(
            gridOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val zoomRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }

        val zoomList = mutableListOf<Button>()
        listOf("0.6x", "1x", "2x", "5x").forEach { label ->
            val button = makeButton(label)
            button.setOnClickListener {
                val ratio = when (label) {
                    "0.6x" -> 0.6f
                    "1x" -> 1f
                    "2x" -> 2f
                    else -> 5f
                }
                setZoom(ratio)
            }
            zoomList.add(button)
            zoomRow.addView(
                button,
                LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
            )
        }
        zoomButtons = zoomList

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }

        val flashButton = makeButton("FLASH")
        flashButton.setOnClickListener {
            flashEnabled = !flashEnabled
            imageCapture?.flashMode =
                if (flashEnabled) ImageCapture.FLASH_MODE_ON
                else ImageCapture.FLASH_MODE_OFF
            flashButton.text = if (flashEnabled) "FLASH ON" else "FLASH"
        }

        val gridButton = makeButton("LƯỚI")
        gridButton.setOnClickListener {
            gridEnabled = !gridEnabled
            gridOverlay.visibility = if (gridEnabled) View.VISIBLE else View.GONE
            gridButton.text = if (gridEnabled) "LƯỚI ON" else "LƯỚI OFF"
        }

        val timerButton = makeButton("HẸN GIỜ")
        timerButton.setOnClickListener {
            timerSeconds = when (timerSeconds) {
                0 -> 3
                3 -> 10
                else -> 0
            }
            timerButton.text = if (timerSeconds == 0) "HẸN GIỜ" else "${timerSeconds}s"
        }

        controls.addView(flashButton, LinearLayout.LayoutParams(0, dp(44), 1f))
        controls.addView(gridButton, LinearLayout.LayoutParams(0, dp(44), 1f))
        controls.addView(timerButton, LinearLayout.LayoutParams(0, dp(44), 1f))

        val captureRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }

        val galleryButton = makeButton("GẦN ĐÂY")
        galleryButton.setOnClickListener { openGallery() }

        val captureButton = Button(this).apply {
            text = "CHỤP"
            textSize = 17f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        captureButton.setOnClickListener { capturePhoto() }

        val switchButton = makeButton("ĐỔI CAM")
        switchButton.setOnClickListener {
            lensFacing =
                if (lensFacing == CameraSelector.LENS_FACING_BACK)
                    CameraSelector.LENS_FACING_FRONT
                else CameraSelector.LENS_FACING_BACK
            startCamera()
        }

        captureRow.addView(galleryButton, LinearLayout.LayoutParams(0, dp(54), 1f))
        captureRow.addView(
            captureButton,
            LinearLayout.LayoutParams(0, dp(58), 1.3f).apply {
                setMargins(dp(6), 0, dp(6), 0)
            }
        )
        captureRow.addView(switchButton, LinearLayout.LayoutParams(0, dp(54), 1f))

        val colorButton = makeButton("COLOR STUDIO  ▾")
        colorButton.setOnClickListener {
            colorPanelVisible = !colorPanelVisible
            colorPanel.visibility = if (colorPanelVisible) View.VISIBLE else View.GONE
            colorButton.text =
                if (colorPanelVisible) "COLOR STUDIO  ▴" else "COLOR STUDIO  ▾"
        }

        colorPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(5), dp(8), dp(5))
            visibility = View.GONE
        }

        addColorSlider("Độ sáng", 0, 200, 100) {
            brightness = it / 100f
            updateColorEffect()
        }
        addColorSlider("Tương phản", 0, 200, 100) {
            contrast = it / 100f
            updateColorEffect()
        }
        addColorSlider("Bão hòa", 0, 200, 100) {
            saturation = it / 100f
            updateColorEffect()
        }
        addColorSlider("Ấm / lạnh", 0, 200, 100) {
            warmth = (it - 100) / 100f
            updateColorEffect()
        }

        val resetButton = makeButton("ĐẶT LẠI MÀU")
        resetButton.setOnClickListener {
            brightness = 1f
            contrast = 1f
            saturation = 1f
            warmth = 0f
            updateColorEffect()
            Toast.makeText(this, "Đã đặt lại thông số màu.", Toast.LENGTH_SHORT).show()
            colorPanelVisible = false
            colorPanel.visibility = View.GONE
            colorButton.text = "COLOR STUDIO  ▾"
        }
        colorPanel.addView(resetButton)

        root.addView(header)
        root.addView(
            cameraContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        root.addView(zoomRow)
        root.addView(controls)
        root.addView(captureRow)
        root.addView(colorButton)
        root.addView(colorPanel)

        setContentView(root)
    }

    private fun addColorSlider(
        label: String,
        minValue: Int,
        maxValue: Int,
        initial: Int,
        onChanged: (Int) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(Color.WHITE)
        }

        val seek = SeekBar(this).apply {
            max = maxValue - minValue
            progress = initial - minValue
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    onChanged(progress + minValue)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }

        row.addView(title, LinearLayout.LayoutParams(dp(85), dp(38)))
        row.addView(seek, LinearLayout.LayoutParams(0, dp(38), 1f))
        colorPanel.addView(row)
    }

    private fun makeButton(textValue: String): Button =
        Button(this).apply {
            text = textValue
            textSize = 10f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(38, 38, 38))
            minHeight = dp(40)
            minimumHeight = dp(40)
            stateListAnimator = null
        }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)

        providerFuture.addListener({
            try {
                cameraProvider = providerFuture.get()

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(
                        if (flashEnabled) ImageCapture.FLASH_MODE_ON
                        else ImageCapture.FLASH_MODE_OFF
                    )
                    .build()

                val selector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()

                cameraProvider?.unbindAll()

                camera = cameraProvider?.bindToLifecycle(
                    this,
                    selector,
                    preview,
                    imageCapture
                )

                statusText.text =
                    if (lensFacing == CameraSelector.LENS_FACING_BACK)
                        "CAMERA SAU"
                    else "CAMERA TRƯỚC"

                camera?.cameraInfo?.zoomState?.observe(this) { state ->
                    if (state != null) updateZoomSelection(state.zoomRatio)
                }

                updateColorEffect()
            } catch (error: Exception) {
                Toast.makeText(
                    this,
                    "Không thể mở camera: ${error.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun setZoom(requestedRatio: Float) {
        val currentCamera = camera ?: return
        val zoomState = currentCamera.cameraInfo.zoomState.value ?: return

        val ratio = requestedRatio.coerceIn(
            zoomState.minZoomRatio,
            zoomState.maxZoomRatio
        )

        currentCamera.cameraControl.setZoomRatio(ratio)
    }

    private fun updateZoomSelection(actualRatio: Float) {
        val labels = listOf(0.6f, 1f, 2f, 5f)
        val selectedIndex = labels.indices.minByOrNull {
            kotlin.math.abs(labels[it] - actualRatio)
        } ?: 1

        zoomButtons.forEachIndexed { index, button ->
            button.setBackgroundColor(
                if (index == selectedIndex)
                    Color.rgb(220, 220, 220)
                else
                    Color.rgb(38, 38, 38)
            )
            button.setTextColor(
                if (index == selectedIndex) Color.BLACK else Color.WHITE
            )
        }
    }

    private fun capturePhoto() {
        val capture = imageCapture ?: run {
            Toast.makeText(this, "Camera chưa sẵn sàng.", Toast.LENGTH_SHORT).show()
            return
        }

        val tempFile = File(cacheDir, "cart3r_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()

        capture.flashMode =
            if (flashEnabled) ImageCapture.FLASH_MODE_ON
            else ImageCapture.FLASH_MODE_OFF

        val takePicture = {
            capture.takePicture(
                outputOptions,
                cameraExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(
                        outputFileResults: ImageCapture.OutputFileResults
                    ) {
                        processAndSavePhoto(tempFile)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        runOnUiThread {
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

        if (timerSeconds > 0) {
            Toast.makeText(
                this,
                "Ảnh sẽ được chụp sau $timerSeconds giây.",
                Toast.LENGTH_SHORT
            ).show()

            android.os.Handler(mainLooper).postDelayed(
                { takePicture() },
                timerSeconds * 1000L
            )
        } else {
            takePicture()
        }
    }

    private fun processAndSavePhoto(tempFile: File) {
        try {
            val original = BitmapFactory.decodeFile(tempFile.absolutePath)
                ?: throw IllegalStateException("Không đọc được ảnh.")

            val outputBitmap = applyColorToBitmap(original)
            val filename = "CART3R_${SimpleDateFormat(
                "yyyyMMdd_HHmmss",
                Locale.US
            ).format(Date())}.jpg"

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/CART3R-CAM"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val uri: Uri? = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            )

            if (uri != null) {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    outputBitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val finishValues = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    contentResolver.update(uri, finishValues, null, null)
                }
            }

            if (original !== outputBitmap) original.recycle()
            outputBitmap.recycle()
            tempFile.delete()

            runOnUiThread {
                Toast.makeText(
                    this,
                    if (uri != null) "Đã lưu ảnh vào Pictures/CART3R-CAM"
                    else "Không thể lưu ảnh.",
                    Toast.LENGTH_LONG
                ).show()
            }
        } catch (error: Exception) {
            runOnUiThread {
                Toast.makeText(
                    this,
                    "Lỗi xử lý ảnh: ${error.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun applyColorToBitmap(source: Bitmap): Bitmap {
        val matrix = createColorMatrix()
        val output = Bitmap.createBitmap(
            source.width,
            source.height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    private fun createColorMatrix(): ColorMatrix {
        val saturationMatrix = ColorMatrix().apply {
            setSaturation(saturation)
        }

        val contrastOffset = 128f * (1f - contrast)
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, contrastOffset,
                0f, contrast, 0f, 0f, contrastOffset,
                0f, 0f, contrast, 0f, contrastOffset,
                0f, 0f, 0f, 1f, 0f
            )
        )

        val brightnessMat
