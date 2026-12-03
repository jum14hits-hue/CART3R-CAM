
package com.cart3r.cam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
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

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var flashButton: TextView
    private lateinit var gridView: View

    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var isFrontCamera = false
    private var isSwitching = false
    private var gridEnabled = false
    private var flashMode = ImageCapture.FLASH_MODE_OFF
    private var selectedZoom = 1f

    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else statusText.text = "Cần quyền camera"
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createCameraUi()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun createCameraUi() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        gridView = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x99FFFFFF.toInt()
                strokeWidth = dp(1).toFloat()
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width / 3f
                val h = height / 3f
                canvas.drawLine(w, 0f, w, height.toFloat(), paint)
                canvas.drawLine(w * 2, 0f, w * 2, height.toFloat(), paint)
                canvas.drawLine(0f, h, width.toFloat(), h, paint)
                canvas.drawLine(0f, h * 2, width.toFloat(), h * 2, paint)
            }
        }.apply {
            visibility = View.GONE
        }
        root.addView(gridView, FrameLayout.LayoutParams(-1, -1))

        statusText = TextView(this).apply {
            text = "ĐANG KHỞI ĐỘNG CAMERA"
            textSize = 10f
            letterSpacing = 0.12f
            setTextColor(0xFFE6D4AE.toInt())
            gravity = Gravity.CENTER
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(8), dp(8))
            background = panelBackground(0xD9141518.toInt(), 22)
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        brand.addView(TextView(this).apply {
            text = "CART3R"
            textSize = 17f
            letterSpacing = 0.16f
            setTextColor(0xFFF2E8D5.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
        })

        brand.addView(TextView(this).apply {
            text = "CAMERA SYSTEM"
            textSize = 8f
            letterSpacing = 0.20f
            setTextColor(0xFFB5A98F.toInt())
        })

        topBar.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))

        flashButton = topAction("FLASH OFF") { cycleFlash() }
        topBar.addView(flashButton)

        topBar.addView(topAction("GRID") {
            gridEnabled = !gridEnabled
            gridView.visibility =
                if (gridEnabled) View.VISIBLE else View.GONE
        })

        topBar.addView(topAction("↻") {
            switchCamera()
        })

        root.addView(
            topBar,
            FrameLayout.LayoutParams(-1, dp(62), Gravity.TOP).apply {
                setMargins(dp(12), dp(14), dp(12), 0)
            }
        )

        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(10))
            background = panelBackground(0xF0101114.toInt(), 26)
        }

        val zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf(0.6f, 1f, 2f, 5f).forEach { zoom ->
            val label = if (zoom == 0.6f) "0.6x" else "${zoom.toInt()}x"

            val item = TextView(this).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(
                    if (zoom == 1f) 0xFFE6D4AE.toInt()
                    else Color.WHITE
                )
                setPadding(dp(17), dp(9), dp(17), dp(9))
                background = panelBackground(
                    if (zoom == 1f) 0xFF393329.toInt()
                    else 0x00222222,
                    18
                )
                setOnClickListener {
                    applyZoom(zoom)
                }
            }

            zoomRow.addView(
                item,
                LinearLayout.LayoutParams(-2, dp(38)).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
            )
        }

        bottomPanel.addView(zoomRow)

        val shutterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(10))
        }

        shutterRow.addView(
            bottomAction("GẦN ĐÂY") {
                Toast.makeText(
                    this@MainActivity,
                    "Ảnh nằm trong Pictures/CART3R-CAM",
                    Toast.LENGTH_SHORT
                ).show()
            },
            LinearLayout.LayoutParams(0, dp(54), 1f)
        )

        val shutter = TextView(this).apply {
            text = "●"
            textSize = 35f
            gravity = Gravity.CENTER
            setTextColor(0xFF171717.toInt())
            background = panelBackground(0xFFE6D4AE.toInt(), 50)
            setOnClickListener { takePhoto() }
        }

        shutterRow.addView(
            shutter,
            LinearLayout.LayoutParams(dp(72), dp(72))
        )

        shutterRow.addView(
            bottomAction("ĐỔI CAM") {
                switchCamera()
            },
            LinearLayout.LayoutParams(0, dp(54), 1f)
        )

        bottomPanel.addView(shutterRow)

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf("ĐÊM", "ẢNH", "CHÂN DUNG", "VIDEO", "PRO").forEach { mode ->
            val item = TextView(this).apply {
                text = mode
                textSize = 9f
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(9), dp(5), dp(9))
                setTextColor(
                    if (mode == "ẢNH") 0xFFE6D4AE.toInt()
                    else 0xFFB8B8B8.toInt()
                )
                if (mode == "ẢNH") {
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }
                setOnClickListener {
                    if (mode != "ẢNH") {
                        Toast.makeText(
                            this@MainActivity,
                            "$mode chưa được triển khai",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            modeRow.addView(
                item,
                LinearLayout.LayoutParams(0, dp(34), 1f)
            )
        }

        bottomPanel.addView(modeRow)

        bottomPanel.addView(TextView(this).apply {
            text = "PHOTO  •  JPEG"
            textSize = 8f
            letterSpacing = 0.16f
            gravity = Gravity.CENTER
            setTextColor(0xFF8D887F.toInt())
            setPadding(0, dp(5), 0, 0)
        })

        root.addView(
            bottomPanel,
            FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
                setMargins(dp(12), 0, dp(12), dp(14))
            }
        )

        setContentView(root)
    }

    private fun topAction(
        label: String,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(0xFFF0E5D1.toInt())
            setPadding(dp(9), dp(10), dp(9), dp(10))
            setOnClickListener { action() }
        }
    }

    private fun bottomAction(
        label: String,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            textSize = 9f
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
            setTextColor(0xFFD8D0C2.toInt())
            setOnClickListener { action() }
        }
    }

    private fun panelBackground(
        color: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0x28FFFFFF)
        }
    }

    private fun startCamera() {
        statusText.text = "ĐANG KHỞI ĐỘNG CAMERA"

        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            try {
                cameraProvider = future.get()
                bindCamera()
            } catch (e: Exception) {
                statusText.text = "KHÔNG THỂ MỞ CAMERA"
                Toast.makeText(
                    this,
                    e.message ?: "Camera error",
                    Toast.LENGTH_LONG
                ).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        isSwitching = true

        try {
            val selector =
                if (isFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                else CameraSelector.DEFAULT_BACK_CAMERA

            if (!provider.hasCamera(selector)) {
                Toast.makeText(
                    this,
                    "Camera không khả dụng",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            val capture = ImageCapture.Builder()
                .setCaptureMode(
                    ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                )
                .setFlashMode(flashMode)
                .build()

            provider.unbindAll()

            camera = provider.bindToLifecycle(
                this,
                selector,
                preview,
                capture
            )

            imageCapture = capture

            statusText.text =
                if (isFrontCamera) "CAMERA TRƯỚC"
                else "CAMERA SAU"

            applyZoom(selectedZoom)

        } catch (e: Exception) {
            statusText.text = "LỖI CAMERA"
            Toast.makeText(
                this,
                e.message ?: "Camera error",
                Toast.LENGTH_LONG
            ).show()
        } finally {
            isSwitching = false
        }
    }

    private fun switchCamera() {
        if (isSwitching) return

        val provider = cameraProvider ?: return

        val nextFront = !isFrontCamera

        val selector =
            if (nextFront) CameraSelector.DEFAULT_FRONT_CAMERA
            else CameraSelector.DEFAULT_BACK_CAMERA

        try {
            if (!provider.hasCamera(selector)) {
                Toast.makeText(
                    this,
                    "Camera không khả dụng",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }

            isFrontCamera = nextFront
            bindCamera()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Không thể đổi camera: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun applyZoom(requested: Float) {
        val activeCamera = camera ?: return
        val state = activeCamera.cameraInfo.zoomState.value ?: return

        val ratio = requested.coerceIn(
            state.minZoomRatio,
            state.maxZoomRatio
        )

        activeCamera.cameraControl.setZoomRatio(ratio)
        selectedZoom = ratio
    }

    private fun cycleFlash() {
        flashMode = when (flashMode) {
            ImageCapture.FLASH_MODE_OFF ->
                ImageCapture.FLASH_MODE_AUTO

            ImageCapture.FLASH_MODE_AUTO ->
                ImageCapture.FLASH_MODE_ON

            else ->
                ImageCapture.FLASH_MODE_OFF
        }

        imageCapture?.flashMode = flashMode

        flashButton.text = when (flashMode) {
            ImageCapture.FLASH_MODE_AUTO -> "FLASH AUTO"
            ImageCapture.FLASH_MODE_ON -> "FLASH ON"
            else -> "FLASH OFF"
        }
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return

        val values = ContentValues().apply {
            put(
                MediaStore.Images.Media.DISPLAY_NAME,
                "CART3R_${System.currentTimeMillis()}.jpg"
            )
            put(
                MediaStore.Images.Media.MIME_TYPE,
                "image/jpeg"
            )
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "Pictures/CART3R-CAM"
            )
        }

        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ).build()

        capture.takePicture(
            output,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(
                    result: ImageCapture.OutputFileResults
                ) {
                    Toast.makeText(
                        this@MainActivity,
                        "Đã lưu ảnh!",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                override fun onError(
                    error: ImageCaptureException
                ) {
                    Toast.makeText(
                        this@MainActivity,
                        "Lỗi chụp: ${error.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
