
package com.cart3r.cam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var flashButton: TextView
    private lateinit var gridView: View
    private lateinit var colorPanel: LinearLayout
    private lateinit var colorToggle: TextView

    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null

    private var isFrontCamera = false
    private var isSwitching = false
    private var gridEnabled = false
    private var colorPanelOpen = false

    private var flashMode = ImageCapture.FLASH_MODE_OFF
    private var selectedZoom = 1f

    private var brightness = 0f
    private var contrast = 1f
    private var saturation = 1f
    private var warmth = 0f

    private val requestPermission =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) startCamera()
            else statusText.text = "CẦN QUYỀN CAMERA"
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createCameraUi()

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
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
            implementationMode =
                PreviewView.ImplementationMode.COMPATIBLE
        }

        root.addView(
            previewView,
            FrameLayout.LayoutParams(-1, -1)
        )

        gridView = object : View(this) {

            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x99FFFFFF.toInt()
                strokeWidth = dp(1).toFloat()
            }

            override fun onDraw(canvas: Canvas) {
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

        root.addView(
            gridView,
            FrameLayout.LayoutParams(-1, -1)
        )

        statusText = TextView(this).apply {
            text = "ĐANG KHỞI ĐỘNG CAMERA"
            textSize = 9f
            setTextColor(0xFFE6D4AE.toInt())
            gravity = Gravity.CENTER
        }

        // TOP BAR

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(7), dp(7), dp(7))
            background = panelBackground(0xD9141518.toInt(), 22)
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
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
            setTextColor(0xFFB5A98F.toInt())
        })

        top.addView(
            brand,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        flashButton = topAction("FLASH OFF") {
            cycleFlash()
        }

        top.addView(flashButton)

        top.addView(topAction("GRID") {
            gridEnabled = !gridEnabled
            gridView.visibility =
                if (gridEnabled) View.VISIBLE else View.GONE
        })

        top.addView(topAction("↻") {
            switchCamera()
        })

        root.addView(
            top,
            FrameLayout.LayoutParams(
                -1,
                dp(62),
                Gravity.TOP
            ).apply {
                setMargins(dp(12), dp(14), dp(12), 0)
            }
        )

        // BOTTOM PANEL

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(9))
            background = panelBackground(0xF0101114.toInt(), 26)
        }

        // ZOOM

        val zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf(0.6f, 1f, 2f, 5f).forEach { z ->

            val label =
                if (z == 0.6f) "0.6x"
                else "${z.toInt()}x"

            zoomRow.addView(
                TextView(this).apply {
                    text = label
                    textSize = 13f
                    gravity = Gravity.CENTER

                    setTextColor(
                        if (z == 1f) 0xFFE6D4AE.toInt()
                        else Color.WHITE
                    )

                    setPadding(
                        dp(17), dp(8), dp(17), dp(8)
                    )

                    background = panelBackground(
                        if (z == 1f) 0xFF393329.toInt()
                        else 0x00222222,
                        18
                    )

                    setOnClickListener {
                        applyZoom(z)
                    }
                },
                LinearLayout.LayoutParams(-2, dp(38)).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
            )
        }

        bottom.addView(zoomRow)

        // COLOR LAB BUTTON

        colorToggle = topAction("COLOR LAB  +") {
            toggleColorPanel()
        }.apply {
            textSize = 10f
            setTextColor(0xFFE6D4AE.toInt())
        }

        bottom.addView(
            colorToggle,
            LinearLayout.LayoutParams(-1, dp(38))
        )

        // COLOR LAB PANEL

        colorPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(5), dp(2), dp(5), dp(5))
        }

        addPresetRow()

        addColorSlider("ĐỘ SÁNG", 0, 100, 50) {
            brightness = it - 50f
            updateColorEffect()
        }

        addColorSlider("TƯƠNG PHẢN", 50, 150, 100) {
            contrast = it / 100f
            updateColorEffect()
        }

        addColorSlider("BÃO HÒA", 0, 200, 100) {
            saturation = it / 100f
            updateColorEffect()
        }

        addColorSlider("NHIỆT ĐỘ", 0, 80, 40) {
            warmth = it - 40f
            updateColorEffect()
        }

        bottom.addView(colorPanel)

        // SHUTTER

        val shutterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9), 0, dp(7))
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

        shutterRow.addView(
            TextView(this).apply {
                text = "●"
                textSize = 35f
                gravity = Gravity.CENTER
                setTextColor(0xFF171717.toInt())
                background = panelBackground(
                    0xFFE6D4AE.toInt(), 50
                )
                setOnClickListener {
                    takePhoto()
                }
            },
            LinearLayout.LayoutParams(dp(72), dp(72))
        )

        shutterRow.addView(
            bottomAction("ĐỔI CAM") {
                switchCamera()
            },
            LinearLayout.LayoutParams(0, dp(54), 1f)
        )

        bottom.addView(shutterRow)

        // MODES

        val modes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        listOf(
            "ĐÊM", "ẢNH", "CHÂN DUNG", "VIDEO", "PRO"
        ).forEach { mode ->

            modes.addView(
                TextView(this).apply {
                    text = mode
                    textSize = 9f
                    gravity = Gravity.CENTER

                    setTextColor(
                        if (mode == "ẢNH") 0xFFE6D4AE.toInt()
                        else 0xFFB8B8B8.toInt()
                    )

                    setOnClickListener {
                        if (mode != "ẢNH") {
                            Toast.makeText(
                                this@MainActivity,
                                "$mode chưa được triển khai",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                LinearLayout.LayoutParams(0, dp(32), 1f)
            )
        }

        bottom.addView(modes)

        bottom.addView(TextView(this).apply {
            text = "PHOTO  •  JPEG"
            textSize = 8f
            gravity = Gravity.CENTER
            setTextColor(0xFF8D887F.toInt())
        })

        root.addView(
            bottom,
            FrameLayout.LayoutParams(
                -1,
                -2,
                Gravity.BOTTOM
            ).apply {
                setMargins(dp(12), 0, dp(12), dp(14))
            }
        )

        setContentView(root)
    }

    // PRESETS

    private fun addPresetRow() {

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val presets = listOf(
            "NATURAL" to floatArrayOf(0f, 1f, 1f, 0f),
            "LEICA" to floatArrayOf(1f, 1.08f, 1.18f, 3f),
            "ZEISS" to floatArrayOf(0f, 1.12f, 1.22f, -2f),
            "OPPO" to floatArrayOf(2f, 1.08f, 1.12f, 4f),
            "IPHONE" to floatArrayOf(1f, 1.04f, 1.08f, 1f)
        )

        presets.forEach { entry ->

            row.addView(
                TextView(this).apply {
                    text = entry.first
                    textSize = 8f
                    gravity = Gravity.CENTER
                    setTextColor(0xFFE6D4AE.toInt())

                    setOnClickListener {
                        val v = entry.second

                        brightness = v[0]
                        contrast = v[1]
                        saturation = v[2]
                        warmth = v[3]

                        updateColorEffect()

                        Toast.makeText(
                            this@MainActivity,
                            "Đã chọn " + entry.first,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                LinearLayout.LayoutParams(0, dp(34), 1f)
            )
        }

        colorPanel.addView(row)
    }

    // COLOR SLIDERS

    private fun addColorSlider(
        title: String,
        min: Int,
        maxValue: Int,
        initial: Int,
        changed: (Int) -> Unit
    ) {

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        row.addView(
            TextView(this).apply {
                text = title
                textSize = 8f
                setTextColor(0xFFD8D0C2.toInt())
            },
            LinearLayout.LayoutParams(dp(88), -2)
        )

        val seek = SeekBar(this).apply {
            max = maxValue - min
            progress = initial - min

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {

                    override fun onProgressChanged(
                        bar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        changed(progress + min)
                    }

                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                }
            )
        }

        row.addView(
            seek,
            LinearLayout.LayoutParams(0, dp(30), 1f)
        )

        colorPanel.addView(row)
    }

    private fun toggleColorPanel() {
        colorPanelOpen = !colorPanelOpen

        colorPanel.visibility =
            if (colorPanelOpen) View.VISIBLE else View.GONE

        colorToggle.text =
            if (colorPanelOpen) "COLOR LAB  -" else "COLOR LAB  +"
    }

    // COLOR PROCESSING

    private fun makeColorMatrix(): ColorMatrix {

        val c = contrast.coerceIn(0.5f, 1.5f)
        val b = brightness.coerceIn(-50f, 50f)
        val w = warmth.coerceIn(-40f, 40f)

        val offset = 128f * (1f - c) + b

        val base = ColorMatrix().apply {
            setSaturation(saturation.coerceIn(0f, 2f))
        }

        val tone = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, offset + w,
                0f, c, 0f, 0f, offset,
                0f, 0f, c, 0f, offset - w,
                0f, 0f, 0f, 1f, 0f
            )
        )

        base.postConcat(tone)
        return base
    }

    private fun updateColorEffect() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            previewView.setRenderEffect(
                RenderEffect.createColorFilterEffect(
                    ColorMatrixColorFilter(makeColorMatrix())
                )
            )
        }
    }

    // CAMERA

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            try {
                cameraProvider = future.get()
                bindCamera()
            } catch (e: Exception) {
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
                if (isFrontCamera)
                    CameraSelector.DEFAULT_FRONT_CAMERA
                else
                    CameraSelector.DEFAULT_BACK_CAMERA

            if (!provider.hasCamera(selector)) return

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
            updateColorEffect()

        } catch (e: Exception) {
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
        if (isSwitching || cameraProvider == null) return

        val next = !isFrontCamera

        val selector =
            if (next)
                CameraSelector.DEFAULT_FRONT_CAMERA
            else
                CameraSelector.DEFAULT_BACK_CAMERA

        if (!cameraProvider!!.hasCamera(selector)) return

        isFrontCamera = next
        bindCamera()
    }

    private fun applyZoom(requested: Float) {
        val active = camera ?: return
        val state = active.cameraInfo.zoomState.value ?: return

        val ratio = requested.coerceIn(
            state.minZoomRatio,
            state.maxZoomRatio
        )

        active.cameraControl.setZoomRatio(ratio)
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

    // TAKE PHOTO AND APPLY COLOR

    private fun takePhoto() {

        val capture = imageCapture ?: return

        val temp = File(
            cacheDir,
            "cart3r_capture_" + System.currentTimeMillis() + ".jpg"
        )

        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(temp).build(),
            ContextCompat.getMainExecutor(this),

            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(
                    result: ImageCapture.OutputFileResults
                ) {
                    processAndSavePhoto(temp)
                }

                override fun onError(error: ImageCaptureException) {
                    temp.delete()
                    Toast.makeText(
                        this@MainActivity,
                        "Lỗi chụp: " + error.message,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }

    private fun processAndSavePhoto(file: File) {

        var decoded: Bitmap? = null
        var rotated: Bitmap? = null
        var outputBitmap: Bitmap? = null

        try {

            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }

            BitmapFactory.decodeFile(file.absolutePath, bounds)

            var sample = 1

            while (
                max(bounds.outWidth / sample, bounds.outHeight / sample) > 2400
            ) {
                sample *= 2
            }

            decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                }
            ) ?: throw IllegalStateException("Không đọc được ảnh")

            val orientation = ExifInterface(file.absolutePath)
                .getAttributeInt(
