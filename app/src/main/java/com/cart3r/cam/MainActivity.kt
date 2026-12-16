
package com.cart3r.cam

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.*
import android.media.Image
import android.media.ImageReader
import android.os.*
import android.provider.MediaStore
import android.view.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private lateinit var cameraManager: CameraManager
    private lateinit var root: FrameLayout
    private lateinit var texture: TextureView

    private var cameraId = ""
    private var cameraDevice: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewBuilder: CaptureRequest.Builder? = null
    private var previewSurface: Surface? = null

    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null

    private var chars: CameraCharacteristics? = null
    private var jpegSize: android.util.Size? = null
    private var rawSize: android.util.Size? = null

    private var opening = false
    private var busy = false
    private var rawEnabled = false
    private var zoomValue = 1f

    private var resolution = "12MP"
    private var rawMode = "JPEG"
    private var aspect = "4:3"
    private var watermark = true
    private var flashEnabled = false
    private var hdrEnabled = true
    private var proEnabled = false

    private var selectedLook = "Tự nhiên"
    private var filterStrength = 100
    private var selectedEffect = "OFF"
    private var styleTone = 0
    private var styleColor = 0
    private var customLut: ColorEngine.Lut3D? = null
    private val imageExecutor = Executors.newSingleThreadExecutor()
    private var renderSequence = 0
    private var isRendering = false

    private var isoValue = 0
    private var shutterValue = 0L
    private var focusValue = -1f
    private var wbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO
    private var evValue = 0

    private var saturation = 1f
    private var contrast = 1f
    private var exposure = 0f
    private var temperature = 0f
    private var tint = 0f
    private var sharpness = 0f
    private var highlights = 0f
    private var shadows = 0f

    private var originalBitmap: Bitmap? = null
    private var editedBitmap: Bitmap? = null
    private var currentPhotoFile: File? = null

    private val permissionCode = 1001

    private val looks = ColorEngine.profileNames.toTypedArray()

    private val gold = Color.rgb(222, 190, 125)
    private val dark = Color.rgb(13, 14, 15)
    private val panelColor = Color.rgb(27, 29, 30)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
        startCameraThread()

        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            buildCameraScreen()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                permissionCode
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        )
        if (requestCode == permissionCode &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            buildCameraScreen()
        } else {
            toast("Cần quyền camera để sử dụng CART3R CAM")
        }
    }

    private fun startCameraThread() {
        cameraThread = HandlerThread("CART3R-Camera").also {
            it.start()
        }
        cameraHandler = Handler(cameraThread!!.looper)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        runOnUiThread {
            Toast.makeText(
                this, message, Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun text(
        value: String,
        size: Float = 13f,
        color: Int = Color.WHITE,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
    }

    private fun rounded(
        color: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun button(
        label: String,
        action: () -> Unit,
        highlighted: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setTextColor(
                if (highlighted) dark else Color.WHITE
            )
            background = rounded(
                if (highlighted) gold else 0xCC292C2D.toInt(),
                24
            )
            setOnClickListener { action() }
        }
    }

    private fun horizontal(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun vertical(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

    private fun buildCameraScreen() {
        closeCamera()

        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        texture = TextureView(this)
        root.addView(
            texture,
            FrameLayout.LayoutParams(-1, -1)
        )

        texture.surfaceTextureListener =
            object : TextureView.SurfaceTextureListener {

                override fun onSurfaceTextureAvailable(
                    surface: SurfaceTexture,
                    width: Int,
                    height: Int
                ) {
                    openCamera()
                }

                override fun onSurfaceTextureSizeChanged(
                    surface: SurfaceTexture,
                    width: Int,
                    height: Int
                ) = Unit

                override fun onSurfaceTextureDestroyed(
                    surface: SurfaceTexture
                ): Boolean = true

                override fun onSurfaceTextureUpdated(
                    surface: SurfaceTexture
                ) = Unit
            }

        buildTopBar()
        buildZoomBar()
        buildBottomBar()

        setContentView(root)

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    private fun buildTopBar() {
        val bar = horizontal().apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(0x99000000.toInt())
        }

        bar.addView(
            text("CART3R", 17f, gold, true),
            LinearLayout.LayoutParams(0, dp(42), 1f)
        )

        bar.addView(button(
            if (flashEnabled) "⚡ BẬT" else "⚡",
            {
                flashEnabled = !flashEnabled
                updatePreview()
                refreshCameraLabels()
            }
        ))

        bar.addView(button(
            if (hdrEnabled) "HDR AUTO" else "HDR OFF",
            {
                hdrEnabled = !hdrEnabled
                updatePreview()
                refreshCameraLabels()
                toast("HDR: ${if (hdrEnabled) "AUTO" else "TẮT"}")
            }
        ))

        bar.addView(button("⚙", { showSettings() }))

        root.addView(
            bar,
            FrameLayout.LayoutParams(-1, dp(58), Gravity.TOP)
        )
    }

    private fun buildZoomBar() {
        val bar = horizontal().apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = rounded(0xAA151515.toInt(), 28)
        }

        listOf(1f, 2f, 3f).forEach { value ->
            bar.addView(button(
                "${value.toInt()}×",
                { setZoom(value) },
                zoomValue == value
            ))
        }

        val params = FrameLayout.LayoutParams(
            -2, dp(48),
            Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
        )
        params.bottomMargin = dp(220)
        root.addView(bar, params)
    }

    private fun buildBottomBar() {
        val bottom = vertical().apply {
            setPadding(dp(12), dp(12), dp(12), dp(18))
            gravity = Gravity.CENTER
            setBackgroundColor(0xEE101112.toInt())
        }

        val status = horizontal()
        status.addView(button(resolution, { chooseResolution() }))
        status.addView(button(rawMode, { chooseRaw() }))
        status.addView(button(
            if (proEnabled) "PRO ON" else "PRO",
            {
                proEnabled = !proEnabled
                showProPanel()
            },
            proEnabled
        ))
        status.addView(button(selectedLook, { showLooks() }))
        bottom.addView(status)
        bottom.addView(button("STYLE PAD · LUT · VHS", { showStylePad() }, true))

        val modes = horizontal().apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(10))
        }

        listOf("ĐÊM", "ẢNH", "CHÂN DUNG", "PRO").forEach { mode ->
            modes.addView(button(
                mode,
                {
                    if (mode == "PRO") {
                        proEnabled = !proEnabled
                        showProPanel()
                    } else {
                        toast("$mode: tùy thuộc khả năng camera")
                    }
                },
                mode == "ẢNH" || (mode == "PRO" && proEnabled)
            ))
        }
        bottom.addView(modes)

        val shutterRow = horizontal().apply {
            gravity = Gravity.CENTER
        }

        shutterRow.addView(button("THƯ VIỆN", { openGallery() }))

        val shutter = TextView(this).apply {
            text = "●"
            textSize = 37f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(gold, 50)
            setOnClickListener { takePhoto() }
        }

        val shutterParams = LinearLayout.LayoutParams(dp(76), dp(76))
        shutterParams.setMargins(dp(28), 0, dp(28), 0)
        shutterRow.addView(shutter, shutterParams)

        shutterRow.addView(button("TỶ LỆ", { chooseAspect() }))
        bottom.addView(shutterRow)

        root.addView(
            bottom,
            FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        )
    }

    private fun refreshCameraLabels() {
        if (!::root.isInitialized) return
        // Cập nhật trạng thái mà không đóng/mở lại camera.
        // Các nút sẽ được dựng lại ở lần mở màn hình tiếp theo.
    }
    
    private fun openCamera() {
        if (opening || cameraDevice != null || !texture.isAvailable) return

        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        try {
            val id = cameraManager.cameraIdList.firstOrNull { camera ->
                cameraManager.getCameraCharacteristics(camera)
                    .get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: run {
                toast("Không tìm thấy camera sau")
                return
            }

            cameraId = id
            chars = cameraManager.getCameraCharacteristics(id)
            configureSizes()
            opening = true

            cameraManager.openCamera(
                id,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        opening = false
                        cameraDevice = camera
                        createSession()
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        opening = false
                        camera.close()
                        cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        opening = false
                        camera.close()
                        cameraDevice = null
                        toast("Camera error: $error")
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            opening = false
            toast("Không mở được camera: ${e.message}")
        }
    }

    private fun configureSizes() {
        val map = chars?.get(
            CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
        ) ?: return

        val sizes = map.getOutputSizes(ImageFormat.JPEG)?.toList()
            ?: emptyList()

        if (sizes.isEmpty()) {
            toast("Camera không cung cấp JPEG")
            return
        }

        fun megapixels(size: android.util.Size): Double =
            size.width.toDouble() * size.height / 1_000_000.0

        jpegSize = if (resolution == "50MP") {
            sizes.filter { megapixels(it) >= 45.0 }
                .minByOrNull { abs(megapixels(it) - 50.0) }
                ?: sizes.maxByOrNull { megapixels(it) }
        } else {
            sizes.minByOrNull { abs(megapixels(it) - 12.0) }
        }

        val rawSizes = map.getOutputSizes(ImageFormat.RAW_SENSOR)
            ?.toList() ?: emptyList()

        rawSize = rawSizes.maxByOrNull {
            it.width.toLong() * it.height
        }

        val actual = jpegSize?.let {
            megapixels(it)
        } ?: 0.0

        if (resolution == "50MP" && actual < 45.0) {
            toast("Camera không có JPEG 50MP. Đang dùng độ phân giải lớn nhất.")
        }
    }

    private fun createSession() {
        val device = cameraDevice ?: return
        val surfaceTexture = texture.surfaceTexture ?: return
        val size = jpegSize ?: return

        try {
            session?.close()
            jpegReader?.close()
            rawReader?.close()

            surfaceTexture.setDefaultBufferSize(size.width, size.height)
            previewSurface = Surface(surfaceTexture)

            jpegReader = ImageReader.newInstance(
                size.width,
                size.height,
                ImageFormat.JPEG,
                2
            )

            jpegReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)

                    val file = File(
                        cacheDir,
                        "CART3R_${System.currentTimeMillis()}.jpg"
                    )
                    FileOutputStream(file).use { it.write(bytes) }

                    runOnUiThread {
                        busy = false
                        showReview(file)
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        busy = false
                        toast("Lỗi nhận ảnh: ${e.message}")
                    }
                } finally {
                    image.close()
                }
            }, cameraHandler)

            val surfaces = mutableListOf(
                previewSurface!!,
                jpegReader!!.surface
            )

            rawEnabled = false

            val capabilities = chars?.get(
                CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES
            )

            val supportsRaw = capabilities?.contains(
                CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW
            ) == true

            if (rawMode != "JPEG" && supportsRaw && rawSize != null) {
                rawReader = ImageReader.newInstance(
                    rawSize!!.width,
                    rawSize!!.height,
                    ImageFormat.RAW_SENSOR,
                    2
                )

                rawReader?.setOnImageAvailableListener({ reader ->
                    val image = reader.acquireNextImage()
                        ?: return@setOnImageAvailableListener

                    try {
                        saveRawImage(image)
                    } finally {
                        image.close()
                    }
                }, cameraHandler)

                surfaces.add(rawReader!!.surface)
                rawEnabled = true
            }

            device.createCaptureSession(
                surfaces,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(configured: CameraCaptureSession) {
                        session = configured
                        startPreview()
                    }

                    override fun onConfigureFailed(failed: CameraCaptureSession) {
                        if (rawEnabled) {
                            rawEnabled = false
                            rawReader?.close()
                            rawReader = null
                            toast("RAW không tương thích session này. Chuyển sang JPEG.")
                            createJpegOnlySession()
                        } else {
                            toast("Không cấu hình được camera.")
                        }
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            toast("Lỗi tạo session: ${e.message}")
        }
    }

    private fun createJpegOnlySession() {
        val device = cameraDevice ?: return
        val surface = previewSurface ?: return
        val jpeg = jpegReader?.surface ?: return

        try {
            device.createCaptureSession(
                listOf(surface, jpeg),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(configured: CameraCaptureSession) {
                        session = configured
                        startPreview()
                    }

                    override fun onConfigureFailed(failed: CameraCaptureSession) {
                        toast("Không thể tạo session JPEG.")
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            toast("Lỗi JPEG session: ${e.message}")
        }
    }

    private fun saveRawImage(image: Image) {
        val result = lastCaptureResult ?: return
        val characteristics = chars ?: return

        try {
            val filename = "CART3R_${System.currentTimeMillis()}.dng"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/CART3R CAM"
                )
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: return

            val creator = DngCreator(characteristics, result)
            contentResolver.openOutputStream(uri)?.use { output ->
                creator.writeImage(output, image)
            }
            creator.close()

            toast("Đã lưu RAW DNG")
        } catch (e: Exception) {
            toast("Không lưu được RAW: ${e.message}")
        }
    }

    private var lastCaptureResult: TotalCaptureResult? = null

    private fun startPreview() {
        val device = cameraDevice ?: return
        val surface = previewSurface ?: return

        try {
            previewBuilder = device.createCaptureRequest(
                CameraDevice.TEMPLATE_PREVIEW
            ).apply {
                addTarget(surface)
                set(
                    CaptureRequest.CONTROL_MODE,
                    CameraMetadata.CONTROL_MODE_AUTO
                )
                applyCameraSettings(this)
            }

            session?.setRepeatingRequest(
                previewBuilder!!.build(),
                null,
                cameraHandler
            )
        } catch (e: Exception) {
            toast("Không thể khởi động preview: ${e.message}")
        }
    }

    private fun applyCameraSettings(builder: CaptureRequest.Builder) {
        val characteristics = chars ?: return

        try {
            val sensorRect = characteristics.get(
                CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE
            )

            if (sensorRect != null) {
                val zoom = zoomValue.coerceAtLeast(1f)
                val centerX = sensorRect.centerX()
                val centerY = sensorRect.centerY()

                val halfWidth =
                    (sensorRect.width() / (2f * zoom)).toInt()
                val halfHeight =
                    (sensorRect.height() / (2f * zoom)).toInt()

                builder.set(
                    CaptureRequest.SCALER_CROP_REGION,
                    Rect(
                        centerX - halfWidth,
                        centerY - halfHeight,
                        centerX + halfWidth,
                        centerY + halfHeight
                    )
                )
            }

            builder.set(
                CaptureRequest.FLASH_MODE,
                if (flashEnabled) {
                    CameraMetadata.FLASH_MODE_TORCH
                } else {
                    CameraMetadata.FLASH_MODE_OFF
                }
            )

            if (isoValue > 0 && shutterValue > 0L) {
                builder.set(
                    CaptureRequest.CONTROL_AE_MODE,
                    CameraMetadata.CONTROL_AE_MODE_OFF
                )
                builder.set(CaptureRequest.SENSOR_SENSITIVITY, isoValue)
                builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterValue)
            } else {
                builder.set(
                    CaptureRequest.CONTROL_AE_MODE,
                    CameraMetadata.CONTROL_AE_MODE_ON
                )
                builder.set(
                    CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                    evValue
                )
            }

            if (focusValue >= 0f) {
                builder.set(
                    CaptureRequest.CONTROL_AF_MODE,
                    CameraMetadata.CONTROL_AF_MODE_OFF
                )
                builder.set(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    focusValue
                )
            } else {
                builder.set(
                    CaptureRequest.CONTROL_AF_MODE,
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }

            builder.set(
                CaptureRequest.CONTROL_AWB_MODE,
                wbMode
            )
        } catch (e: Exception) {
            // Một số thông số có thể không được HAL hỗ trợ.
        }
    }

    private fun updatePreview() {
        try {
            previewBuilder?.let { builder ->
                applyCameraSettings(builder)
                session?.setRepeatingRequest(
                    builder.build(),
                    null,
                    cameraHandler
                )
            }
        } catch (e: Exception) {
            toast("Không cập nhật được preview: ${e.message}")
        }
    }

    private fun setZoom(value: Float) {
        val maxZoom = chars?.get(
            CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM
        ) ?: 1f

        zoomValue = value.coerceIn(1f, maxZoom)
        updatePreview()
    }

    private fun takePhoto() {
        val device = cameraDevice ?: return
        val activeSession = session ?: return
        val reader = jpegReader ?: return

        if (busy) return
        busy = true

        try {
            val builder = device.createCaptureRequest(
                CameraDevice.TEMPLATE_STILL_CAPTURE
            ).apply {
                addTarget(reader.surface)
                applyCameraSettings(this)
                set(
                    CaptureRequest.JPEG_ORIENTATION,
                    getJpegOrientation()
                )
            }

            activeSession.capture(
                builder.build(),
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        lastCaptureResult = result
                    }

                    override fun onCaptureFailed(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        failure: CaptureFailure
                    ) {
                        busy = false
                        toast("Chụp ảnh thất bại.")
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            busy = false
            toast("Lỗi chụp ảnh: ${e.message}")
        }
    }

    private fun getJpegOrientation(): Int {
        val sensorOrientation = chars?.get(
            CameraCharacteristics.SENSOR_ORIENTATION
        ) ?: 0

        val rotation = when (windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }

        return (sensorOrientation + rotation + 360) % 360
    }
    
    private fun showSettings() {
        val options = arrayOf(
            "Độ phân giải",
            "RAW / JPEG",
            "Bộ màu",
            "Watermark",
            "Chế độ PRO",
            "Tỷ lệ ảnh"
        )

        AlertDialog.Builder(this)
            .setTitle("CART3R CAM · CÀI ĐẶT")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> chooseResolution()
                    1 -> chooseRaw()
                    2 -> showLooks()
                    3 -> {
                        watermark = !watermark
                        toast("Watermark: ${if (watermark) "BẬT" else "TẮT"}")
                    }
                    4 -> showProPanel()
                    5 -> chooseAspect()
                }
            }
            .setNegativeButton("ĐÓNG", null)
            .show()
    }

    private fun chooseResolution() {
        val options = arrayOf("12MP", "50MP")

        AlertDialog.Builder(this)
            .setTitle("Độ phân giải JPEG")
            .setSingleChoiceItems(
                options,
                if (resolution == "50MP") 1 else 0
            ) { dialog, which ->
                resolution = options[which]
                dialog.dismiss()
                configureSizes()
                toast("Đã chọn $resolution. Kích thước thực tế tùy camera.")
                restartCameraSession()
            }
            .setNegativeButton("HỦY", null)
            .show()
    }

    private fun chooseRaw() {
        val options = arrayOf(
            "JPEG",
            "JPEG + RAW DNG"
        )

        AlertDialog.Builder(this)
            .setTitle("Định dạng ảnh")
            .setSingleChoiceItems(
                options,
                if (rawMode == "JPEG") 0 else 1
            ) { dialog, which ->
                rawMode = options[which]
                dialog.dismiss()

                if (rawMode != "JPEG" && rawSize == null) {
                    toast("Camera không cung cấp RAW_SENSOR.")
                    rawMode = "JPEG"
                }

                restartCameraSession()
            }
            .setNegativeButton("HỦY", null)
            .show()
    }

    private fun restartCameraSession() {
        val device = cameraDevice
        if (device == null) {
            refreshCameraLabels()
            return
        }

        session?.close()
        session = null
        createSession()
    }

    private fun showLooks() = showStylePad()

    private fun showStylePad() {
        val panel = vertical().apply {
            setPadding(dp(18), dp(10), dp(18), dp(8))
        }
        panel.addView(text("PROFILE MÀU", 13f, gold, true))
        val profileSpinner = Spinner(this)
        profileSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, looks
        )
        profileSpinner.setSelection(looks.indexOf(selectedLook).coerceAtLeast(0))
        profileSpinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    selectedLook = looks[position]
                }
            }
        panel.addView(profileSpinner)

        fun addStyleSlider(labelText: String, initial: Int, maxValue: Int, update: (Int) -> Unit) {
            val label = text(labelText + ": " + initial, 12f)
            panel.addView(label)
            panel.addView(SeekBar(this).apply {
                max = maxValue
                progress = initial.coerceIn(0, maxValue)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) {
                            label.text = labelText + ": " + progress
                            update(progress)
                        }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            })
        }

        addStyleSlider("Cường độ", filterStrength, 200) { filterStrength = it }
        addStyleSlider("Tone", styleTone + 100, 200) { styleTone = it - 100 }
        addStyleSlider("Color", styleColor + 100, 200) { styleColor = it - 100 }
        panel.addView(button("HIỆU ỨNG: " + selectedEffect, { chooseAnalogEffect() }))
        panel.addView(button(
            if (customLut == null) "NẠP LUT .CUBE" else "ĐỔI LUT .CUBE",
            { openLutPicker() }
        ))
        panel.addView(button("BỎ LUT ĐANG NẠP", {
            customLut = null
            toast("Đã bỏ LUT tùy chỉnh")
        }))

        val scroll = ScrollView(this)
        scroll.addView(panel)
        AlertDialog.Builder(this)
            .setTitle("CART3R STYLE PAD")
            .setView(scroll)
            .setPositiveButton("XONG", null)
            .setNegativeButton("ĐÓNG", null)
            .show()
    }

    private fun chooseAnalogEffect() {
        val options = arrayOf("OFF", "NTSC", "VHS", "NTSC + VHS")
        AlertDialog.Builder(this)
            .setTitle("Giả lập analog / retro")
            .setSingleChoiceItems(options, options.indexOf(selectedEffect).coerceAtLeast(0)) { dialog, which ->
                selectedEffect = options[which]
                dialog.dismiss()
                showStylePad()
            }
            .setNegativeButton("HỦY", null)
            .show()
    }

    private fun openLutPicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, 4202)
        } catch (e: Exception) {
            toast("Không mở được trình chọn LUT: " + e.message)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 4202 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                val cubeText = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalArgumentException("Không đọc được tệp LUT")
                customLut = ColorEngine.parseCube(cubeText)
                toast("Đã nạp LUT 3D: " + customLut?.size + "³")
            } catch (e: Exception) {
                customLut = null
                toast("LUT không hợp lệ: " + (e.message ?: "lỗi định dạng"))
            }
        }
    }

    private fun showProPanel() {
        val panel = vertical().apply {
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }

        val isoLabel = text(
            "ISO: ${if (isoValue == 0) "AUTO" else isoValue}",
            14f, gold, true
        )
        panel.addView(isoLabel)

        addProSlider(
            panel, "ISO", 0, 6400,
            isoValue.coerceIn(0, 6400)
        ) {
            isoValue = it
            isoLabel.text = "ISO: ${if (it == 0) "AUTO" else it}"
            updatePreview()
        }

        val shutterLabel = text(
            "Shutter: ${if (shutterValue == 0L) "AUTO" else shutterValue}",
            14f, gold, true
        )
        panel.addView(shutterLabel)

        addProSlider(panel, "Shutter (ms)", 0, 1000, 0) {
            shutterValue = it * 1_000_000L
            shutterLabel.text =
                "Shutter: ${if (it == 0) "AUTO" else "${it}ms"}"
            updatePreview()
        }

        val evLabel = text("EV: $evValue", 14f, gold, true)
        panel.addView(evLabel)

        addProSlider(panel, "EV", -4, 4, evValue + 4) {
            evValue = it - 4
            evLabel.text = "EV: $evValue"
            updatePreview()
        }

        val focusLabel = text(
            "Focus: ${if (focusValue < 0f) "AUTO" else focusValue}",
            14f, gold, true
        )
        panel.addView(focusLabel)

        addProSlider(panel, "MF", 0, 100, 0) {
            val maxFocus = chars?.get(
                CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE
            ) ?: 0f

            focusValue = if (it == 0 || maxFocus <= 0f) {
                -1f
            } else {
                maxFocus * it / 100f
            }

            focusLabel.text =
                if (focusValue < 0f) "Focus: AUTO"
                else "Focus: MANUAL"
            updatePreview()
        }

        val wbOptions = arrayOf(
            "Auto", "Daylight", "Cloudy",
            "Tungsten", "Fluorescent"
        )

        val wbValues = intArrayOf(
            CameraMetadata.CONTROL_AWB_MODE_AUTO,
            CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
            CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
            CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT,
            CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT
        )

        panel.addView(text("White Balance", 14f, gold, true))

        val wbSpinner = Spinner(this)
        wbSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            wbOptions
        )
        panel.addView(wbSpinner)

        wbSpinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>?
                ) {}

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    wbMode = wbValues[position]
                    updatePreview()
                }
            }

        val scroll = ScrollView(this)
        scroll.addView(panel)

        AlertDialog.Builder(this)
            .setTitle("CART3R PRO")
            .setView(scroll)
            .setPositiveButton("ĐÓNG", null)
            .show()
    }

    private fun addProSlider(
        parent: LinearLayout,
        title: String,
        minValue: Int,
        maxValue: Int,
        initial: Int,
        onChange: (Int) -> Unit
    ) {
        val label = text("$title: $initial", 12f)
        parent.addView(label)

        val seek = SeekBar(this).apply {
            max = maxValue - minValue
            progress = (initial - minValue).coerceIn(0, max)

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        bar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        val value = progress + minValue
                        label.text = "$title: $value"
                        if (fromUser) onChange(value)
                    }

                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                }
            )
        }

        parent.addView(seek)
    }

    private fun chooseAspect() {
        val options = arrayOf(
            "4:3", "16:9", "3:4", "1:1", "9:16"
        )

        AlertDialog.Builder(this)
            .setTitle("Tỷ lệ khung hình")
            .setSingleChoiceItems(
                options,
                options.indexOf(aspect).coerceAtLeast(0)
            ) { dialog, which ->
                aspect = options[which]
                dialog.dismiss()
                toast("Đã chọn tỷ lệ $aspect")
            }
            .setNegativeButton("HỦY", null)
            .show()
    }

    private fun openGallery() {
        try {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW
            ).apply {
                setDataAndType(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    "image/*"
                )
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            toast("Không mở được thư viện ảnh.")
        }
    }
    
    private fun showReview(file: File) {
        currentPhotoFile = file

        try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(file.absolutePath, options)

            val maxDimension = max(options.outWidth, options.outHeight)
            var sample = 1
            while (maxDimension / sample > 1800) {
                sample *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }

            val bitmap = BitmapFactory.decodeFile(
                file.absolutePath,
                decodeOptions
            ) ?: throw Exception("Không đọc được ảnh")

            originalBitmap?.recycle()
            originalBitmap = bitmap
            editedBitmap?.recycle()
            editedBitmap = null

            saturation = 1f
            contrast = 1f
            exposure = 0f
            temperature = 0f
            tint = 0f
            sharpness = 0f
            highlights = 0f
            shadows = 0f

            buildReviewScreen()
        } catch (e: Exception) {
            busy = false
            toast("Lỗi mở ảnh: ${e.message}")
        }
    }

    private fun buildReviewScreen() {
        val source = originalBitmap ?: return

        closeCamera()

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val header = horizontal()
        header.addView(
            text("CART3R EDITOR", 17f, gold, true),
            LinearLayout.LayoutParams(0, dp(44), 1f)
        )
        header.addView(button("ĐÓNG", {
            releaseBitmaps()
            buildCameraScreen()
        }))
        screen.addView(header)

        val preview = ImageView(this).apply {
            setImageBitmap(source)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            layoutParams = LinearLayout.LayoutParams(
                -1, 0, 1f
            )
        }
        screen.addView(preview)

        val scroll = ScrollView(this)
        val controls = vertical()

        addEditSlider(controls, "Bão hòa", 0, 200, 100) {
            saturation = it / 100f
            renderEdited(preview)
        }

        addEditSlider(controls, "Tương phản", 50, 150, 100) {
            contrast = it / 100f
            renderEdited(preview)
        }

        addEditSlider(controls, "Phơi sáng", -100, 100, 0) {
            exposure = it / 100f
            renderEdited(preview)
        }

        addEditSlider(controls, "Nhiệt độ màu", -100, 100, 0) {
            temperature = it / 100f
            renderEdited(preview)
        }

        addEditSlider(controls, "Tint", -100, 100, 0) {
            tint = it / 100f
            renderEdited(preview)
        }

        addEditSlider(controls, "Vùng sáng", -100, 100, 0) {
            highlights = it / 100f
            renderEdited(preview)
        }

        addEditSlider(controls, "Vùng tối", -100, 100, 0) {
            shadows = it / 100f
            renderEdited(preview)
        }

        addEditSlider(controls, "Độ nét", 0, 100, 0) {
            sharpness = it / 100f
            renderEdited(preview)
        }

        addEditSlider(
            controls, "Cường độ profile", 0, 200, filterStrength
        ) {
            filterStrength = it
            renderEdited(preview)
        }

        scroll.addView(controls)
        screen.addView(
            scroll,
            LinearLayout.LayoutParams(-1, dp(250))
        )

        val actions = horizontal().apply {
            gravity = Gravity.CENTER
        }

        actions.addView(button("CHỤP LẠI", {
            releaseBitmaps()
            busy = false
            buildCameraScreen()
        }))

        actions.addView(button("LƯU ẢNH", {
            saveEdited()
        }, true))

        screen.addView(actions)

        setContentView(screen)
        renderEdited(preview)
    }

    private fun addEditSlider(
        parent: LinearLayout,
        title: String,
        minValue: Int,
        maxValue: Int,
        initial: Int,
        onChange: (Int) -> Unit
    ) {
        val label = text("$title: $initial", 12f)
        parent.addView(label)

        val seek = SeekBar(this).apply {
            max = maxValue - minValue
            progress = (initial - minValue).coerceIn(0, max)

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        bar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        val value = progress + minValue
                        label.text = "$title: $value"
                        if (fromUser) onChange(value)
                    }

                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                }
            )
        }

        parent.addView(seek)
    }

    private fun renderEdited(preview: ImageView) {
        val source = originalBitmap ?: return
        val token = ++renderSequence
        val look = selectedLook
        val strength = filterStrength
        val tone = styleTone
        val color = styleColor
        val effect = selectedEffect
        val lut = customLut
        val sat = saturation
        val con = contrast
        val exp = exposure
        val temp = temperature
        val tintValue = tint
        isRendering = true

        imageExecutor.execute {
            val output = try {
                ColorEngine.apply(
                    source, look, strength, tone, color, effect, lut,
                    sat, con, exp, temp, tintValue
                )
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (token != renderSequence || originalBitmap !== source || isFinishing) {
                    output?.recycle()
                    return@runOnUiThread
                }
                isRendering = false
                if (output == null) {
                    toast("Không xử lý được ảnh màu.")
                } else {
                    editedBitmap?.recycle()
                    editedBitmap = output
                    preview.setImageBitmap(output)
                }
            }
        }
    }

    private fun saveEdited() {
        if (isRendering) {
            toast("Đang xử lý màu, chờ một chút rồi lưu ảnh.")
            return
        }
        val source = editedBitmap ?: originalBitmap ?: return

        try {
            val output = Bitmap.createBitmap(
                source.width,
                source.height,
                Bitmap.Config.ARGB_8888
            )

            Canvas(output).drawBitmap(source, 0f, 0f, Paint())

            if (watermark) {
                val canvas = Canvas(output)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = max(18f, output.width / 45f)
                    typeface = Typeface.create(
                        Typeface.DEFAULT,
                        Typeface.BOLD
                    )
                    setShadowLayer(4f, 1f, 1f, Color.BLACK)
                }

                val label = "CART3R CAM"
                canvas.drawText(
                    label,
                    output.width - paint.measureText(label) - 24f,
                    output.height - 28f,
                    paint
                )
            }

            val filename =
                "CART3R_${System.currentTimeMillis()}.jpg"

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/CART3R CAM"
                )
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: throw Exception("Không tạo được tệp ảnh")

            val saved = contentResolver.openOutputStream(uri)?.use {
                output.compress(Bitmap.CompressFormat.JPEG, 95, it)
            } ?: false

            output.recycle()

            if (!saved) throw Exception("Không ghi được JPEG")

            toast("Đã lưu ảnh vào Pictures/CART3R CAM")
            releaseBitmaps()
            busy = false
            buildCameraScreen()
        } catch (e: Exception) {
            toast("Lỗi lưu ảnh: ${e.message}")
        }
    }

    private fun releaseBitmaps() {
        renderSequence++
        isRendering = false
        originalBitmap?.recycle()
        originalBitmap = null

        editedBitmap?.recycle()
        editedBitmap = null
    }

    private fun closeCamera() {
        try {
            session?.close()
            session = null

            cameraDevice?.close()
            cameraDevice = null

            jpegReader?.close()
            jpegReader = null

            rawReader?.close()
            rawReader = null

            previewSurface?.release()
            previewSurface = null

            opening = false
        } catch (_: Exception) {
        }
    }

    override fun onPause() {
        closeCamera()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()

        if (::texture.isInitialized &&
            texture.isAvailable &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            openCamera()
        }
    }

    override fun onDestroy() {
        closeCamera()
        releaseBitmaps()

        cameraThread?.quitSafely()
        imageExecutor.shutdownNow()
        cameraThread = null
        cameraHandler = null

        super.onDestroy()
    }
}
