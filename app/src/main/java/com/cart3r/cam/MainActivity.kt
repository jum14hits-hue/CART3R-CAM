
package com.cart3r.cam

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.DngCreator
import android.hardware.camera2.params.StreamConfigurationMap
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private lateinit var cameraManager: CameraManager
    private lateinit var root: FrameLayout
    private lateinit var texture: TextureView
    private lateinit var previewSurface: Surface

    private var cameraId: String = ""
    private var cameraDevice: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewBuilder: CaptureRequest.Builder? = null

    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null

    private var chars: CameraCharacteristics? = null
    private var jpegSize: android.util.Size? = null
    private var rawSize: android.util.Size? = null

    private var captureResult: TotalCaptureResult? = null
    private var pendingRaw: Image? = null

    private var rawSessionEnabled = false
    private var busy = false
    private var opening = false

    private var resolution = "12MP"
    private var rawMode = "JPEG + RAW"
    private var aspect = "4:3"
    private var watermark = true
    private var flashEnabled = false
    private var hdrEnabled = true
    private var proEnabled = false
    private var selectedLook = "Tự nhiên"

    private var isoValue = 0
    private var shutterValue = 0
    private var focusValue = 0
    private var wbMode = CameraMetadata.CONTROL_AWB_MODE_AUTO
    private var evValue = 0

    private var saturation = 100
    private var contrast = 100
    private var exposure = 0
    private var temperature = 0
    private var tint = 0
    private var sharpness = 0
    private var highlights = 0
    private var shadows = 0
    private var filterStrength = 100

    private var originalBitmap: Bitmap? = null
    private var editedBitmap: Bitmap? = null
    private var currentPhotoFile: File? = null
    private var reviewImage: ImageView? = null

    private var actualResolutionText = "Đang dò camera"

    private val permissionCode = 1001

    private val looks = arrayOf(
        "Tự nhiên",
        "OPPO Natural",
        "Hasselblad",
        "Vivo Zeiss",
        "Leica",
        "ARRI 2049",
        "Kodak Gold",
        "Kodak Portra",
        "Fuji Chrome",
        "Fuji Velvia",
        "Cinematic",
        "Vivid",
        "Pastel",
        "Moody",
        "Vintage",
        "B&W"
    )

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

    private fun startCameraThread() {
        cameraThread = HandlerThread("CART3R-Camera").also { it.start() }
        cameraHandler = Handler(cameraThread!!.looper)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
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
            if (bold) setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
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
            setTextColor(if (highlighted) dark else Color.WHITE)
            setBackground(
                rounded(
                    if (highlighted) gold else 0xCC292C2D.toInt(),
                    24
                )
            )
            setOnClickListener { action() }
        }
    }

    private fun rounded(color: Int, radius: Int): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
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
                ) {}

                override fun onSurfaceTextureDestroyed(
                    surface: SurfaceTexture
                ): Boolean = true

                override fun onSurfaceTextureUpdated(
                    surface: SurfaceTexture
                ) {}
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

        bar.addView(button(if (flashEnabled) "⚡ BẬT" else "⚡", {
            flashEnabled = !flashEnabled
            updatePreview()
            toast(if (flashEnabled) "Flash bật" else "Flash tắt")
            buildCameraScreenControlsRefresh()
        }))

        bar.addView(button(if (hdrEnabled) "HDR AUTO" else "HDR OFF", {
            hdrEnabled = !hdrEnabled
            updatePreview()
            toast("HDR: ${if (hdrEnabled) "AUTO" else "TẮT"}")
            buildCameraScreenControlsRefresh()
        }))

        bar.addView(button("⚙", { showSettings() }))

        root.addView(
            bar,
            FrameLayout.LayoutParams(
                -1, dp(58), Gravity.TOP
            )
        )
    }

    private fun buildZoomBar() {
        val bar = horizontal().apply {
            gravity = Gravity.CENTER
            setPadding(8, 8, 8, 8)
            background = rounded(0xAA151515.toInt(), 28)
        }

        listOf("0.6×", "1×", "2×", "3×").forEach { zoom ->
            bar.addView(
                button(zoom, {
                    val value = zoom.replace("×", "").toFloat()
                    setZoom(value)
                }, zoom == "1×")
            )
        }

        val params = FrameLayout.LayoutParams(
            -2, dp(48), Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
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
        status.addView(
            button(resolution, { chooseResolution() })
        )
        status.addView(
            button(rawMode, { chooseRaw() })
        )
        status.addView(
            button(if (proEnabled) "PRO ON" else "PRO", {
                proEnabled = !proEnabled
                showProPanel()
            }, proEnabled)
        )
        status.addView(
            button(selectedLook, { showLooks() })
        )
        bottom.addView(status)

        val modes = horizontal().apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(10))
        }

        listOf("ĐÊM", "ẢNH", "CHÂN DUNG", "PRO").forEach { mode ->
            modes.addView(
                button(
                    mode,
                    {
                        if (mode == "PRO") {
                            proEnabled = !proEnabled
                            showProPanel()
                        } else {
                            toast("$mode: tùy thuộc chế độ camera hỗ trợ")
                        }
                    },
                    (mode == "PRO" && proEnabled) || mode == "ẢNH"
                )
            )
        }

        bottom.addView(modes)

        val shutterRow = horizontal().apply {
            gravity = Gravity.CENTER
        }

        shutterRow.addView(
            button("ẢNH", { openGallery() })
        )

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

        shutterRow.addView(
            button("TỶ LỆ", { chooseAspect() })
        )

        bottom.addView(shutterRow)

        root.addView(
            bottom,
            FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        )
    }

    private fun buildCameraScreenControlsRefresh() {
        if (!::root.isInitialized) return
        buildCameraScreen()
    }

    private fun openCamera() {
        if (opening || cameraDevice != null) return
        if (!texture.isAvailable) return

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
                        runOnUiThread {
                            toast("Camera error: $error")
                        }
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

        fun mp(size: android.util.Size): Double =
            size.width.toDouble() * size.height / 1_000_000.0

        if (sizes.isEmpty()) return

        if (resolution == "50MP") {
            val candidates = sizes.filter { mp(it) >= 45.0 }
            jpegSize = candidates.minByOrNull {
                abs(mp(it) - 50.0)
            }

            if (jpegSize == null) {
                jpegSize = sizes.maxByOrNull { mp(it) }
                actualResolutionText = "50MP không được camera cung cấp"
            } else {
                actualResolutionText =
                    "${"%.1f".format(Locale.US, mp(jpegSize!!))}MP"
            }
        } else {
            jpegSize = sizes.minByOrNull {
                abs(mp(it) - 12.0)
            }
            actualResolutionText =
                "${"%.1f".format(Locale.US, mp(jpegSize!!))}MP"
        }

        val rawSizes = map.getOutputSizes(ImageFormat.RAW_SENSOR)
            ?.toList() ?: emptyList()

        rawSize = rawSizes.maxByOrNull {
            it.width.toLong() * it.height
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
            previewSurface = Surface(surfaceTexture)

            surfaceTexture.setDefaultBufferSize(
                size.width, size.height
            )

            jpegReader = ImageReader.newInstance(
                size.width,
                size.height,
                ImageFormat.JPEG,
                2
            )

            jpegReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireNextImage()
                    ?: return@setOnImageAvailableListener

                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)

                    val file = File(
                        cacheDir,
                        "cart3r_${System.currentTimeMillis()}.jpg"
                    )

                    FileOutputStream(file).use {
                        it.write(bytes)
                    }

                    runOnUiThread {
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
                previewSurface,
                jpegReader!!.surface
            )

            rawSessionEnabled = false

            val rawSupported =
                chars?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?.contains(
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW
                    ) == true

            if (
                rawMode != "JPEG" &&
                rawSupported &&
                rawSize != null
            ) {
                rawReader = ImageReader.newInstance(
                    rawSize!!.width,
                    rawSize!!.height,
                    ImageFormat.RAW_SENSOR,
                    2
                )

                rawReader?.setOnImageAvailableListener({ reader ->
                    val image = reader.acquireNextImage()
                        ?: return@setOnImageAvailableListener

                    synchronized(this) {
                        pendingRaw?.close()
                        pendingRaw = image
                        trySaveRaw()
                    }
                }, cameraHandler)

                surfaces.add(rawReader!!.surface)
                rawSessionEnabled = true
            }

            device.createCaptureSession(
                surfaces,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(
                        configured: CameraCaptureSession
                    ) {
                        session = configured
                        startPreview()
                    }

                    override fun onConfigureFailed(
                        failed: CameraCaptureSession
                    ) {
                        if (rawSessionEnabled) {
                            runOnUiThread {
                                toast("RAW không ghép được với luồng camera này. Đang thử JPEG.")
                            }
                            rawSessionEnabled = false
                            rawReader?.close()
                            rawReader = null
                            createJpegOnlySession()
                        } else {
                            runOnUiThread {
                                toast("Không cấu hình được camera.")
                            }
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
        try {
            val surface = previewSurface
            val jpeg = jpegReader?.surface ?: return

            device.createCaptureSession(
                listOf(surface, jpeg),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s: CameraCaptureSession) {
                        session = s
                        startPreview()
                    }

                    override fun onConfigureFailed(s: CameraCaptureSession) {
                        runOnUiThread {
                            toast("Camera không hỗ trợ cấu hình JPEG này.")
                        }
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            toast("Lỗi JPEG session: ${e.message}")
        }
    }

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
            runOnUiThread {
                toast("Không thể khởi động preview: ${e.message}")
            }
        }
    }

    private fun applyCameraSettings(builder: CaptureRequest.Builder) {
        try {
            val characteristics =
                cameraManager.getCameraCharacteristics(cameraId)

            val zoom = zoomValue.coerceAtLeast(1f)
            val sensorRect =
                characteristics.get(
                    CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE
                )

            if (sensorRect != null) {
                val centerX = sensorRect.centerX()
                val centerY = sensorRect.centerY()
                val halfWidth = (sensorRect.width() / (2f * zoom)).toInt()
                val halfHeight = (sensorRect.height() / (2f * zoom)).toInt()

                val crop = Rect(
                    centerX - halfWidth,
                    centerY - halfHeight,
                    centerX + halfWidth,
                    centerY + halfHeight
                )
                builder.set(CaptureRequest.SCALER_CROP_REGION, crop)
            }

            if (flashEnabled) {
                builder.set(
                    CaptureRequest.FLASH_MODE,
                    CameraMetadata.FLASH_MODE_TORCH
                )
            } else {
                builder.set(
                    CaptureRequest.FLASH_MODE,
                    CameraMetadata.FLASH_MODE_OFF
                )
            }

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
            }

            builder.set(
                CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                evValue
            )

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
                when (whiteBalance) {
                    "Daylight" -> CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT
                    "Cloudy" -> CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                    "Tungsten" -> CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT
                    "Fluorescent" -> CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT
                    else -> CameraMetadata.CONTROL_AWB_MODE_AUTO
                }
            )
        } catch (_: Exception) {
        }
    }

    private fun setZoom(value: Float) {
        zoomValue = value.coerceAtLeast(1f)
        try {
            previewBuilder?.let {
                applyCameraSettings(it)
                session?.setRepeatingRequest(
                    it.build(),
                    null,
                    cameraHandler
                )
            }
        } catch (e: Exception) {
            toast("Không đổi được zoom: ${e.message}")
        }
    }

    private fun takePhoto() {
        val device = cameraDevice ?: return
        val activeSession = session ?: return
        val reader = jpegReader ?: return

        if (busy) return
        busy = true

        try {
            val captureBuilder = device.createCaptureRequest(
                CameraDevice.TEMPLATE_STILL_CAPTURE
            ).apply {
                addTarget(reader.surface)
                applyCameraSettings(this)
                set(
                    CaptureRequest.CONTROL_AF_MODE,
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
                set(
                    CaptureRequest.JPEG_ORIENTATION,
                    getJpegOrientation()
                )
            }

            activeSession.capture(
                captureBuilder.build(),
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        captureResult = result
                    }

                    override fun onCaptureFailed(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        failure: CaptureFailure
                    ) {
                        busy = false
                        runOnUiThread {
                            toast("Chụp ảnh thất bại.")
                        }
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
        return try {
            val characteristics =
                cameraManager.getCameraCharacteristics(cameraId)
            val sensorOrientation =
                characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
            val rotation = windowManager.defaultDisplay.rotation

            val degrees = when (rotation) {
                Surface.ROTATION_90 -> 90
                Surface.ROTATION_180 -> 180
                Surface.ROTATION_270 -> 270
                else -> 0
            }

            (sensorOrientation + degrees + 360) % 360
        } catch (_: Exception) {
            0
        }
    }

    private fun saveJpeg(bytes: ByteArray) {
        val file = File(cacheDir, "cart3r_capture.jpg")
        try {
            file.writeBytes(bytes)
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            if (bitmap == null) {
                busy = false
                toast("Không đọc được ảnh JPEG.")
                return
            }

            originalBitmap?.recycle()
            originalBitmap = bitmap
            editedBitmap?.recycle()
            editedBitmap = null

            runOnUiThread {
                busy = false
                showReview()
            }
        } catch (e: Exception) {
            busy = false
            runOnUiThread {
                toast("Lỗi lưu JPEG: ${e.message}")
            }
        }
    }

    private fun showReview() {
        val bitmap = originalBitmap ?: return
        closeCamera()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(16, 16, 16, 16)
        }

        val preview = ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(preview)

        val scroll = ScrollView(this)
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        addEditSlider(controls, "Độ bão hòa", 0, 200, 100) {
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

        scroll.addView(controls)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                260
            )
        )

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        addButton(buttons, "CHỤP LẠI") {
            releaseBitmaps()
            buildCameraScreen()
        }
        addButton(buttons, "LƯU ẢNH") {
            saveEdited()
        }

        root.addView(buttons)
        setContentView(root)
    }

    private fun addEditSlider(
        parent: LinearLayout,
        title: String,
        min: Int,
        max: Int,
        initial: Int,
        onChange: (Int) -> Unit
    ) {
        val label = TextView(this).apply {
            text = "$title: $initial"
            setTextColor(Color.WHITE)
            textSize = 13f
        }
        parent.addView(label)

        val slider = SeekBar(this).apply {
            this.max = max - min
            progress = initial - min
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        val value = progress + min
                        label.text = "$title: $value"
                        onChange(value)
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                }
            )
        }
        parent.addView(slider)
    }

    private fun renderEdited(preview: ImageView) {
        val source = originalBitmap ?: return
        try {
            val matrix = ColorMatrix()
            matrix.setSaturation(saturation)

            val color = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, exposure * 255f,
                    0f, contrast, 0f, 0f, exposure * 255f,
                    0f, 0f, contrast, 0f, exposure * 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            matrix.postConcat(color)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }

            val output = Bitmap.createBitmap(
                source.width,
                source.height,
                Bitmap.Config.ARGB_8888
            )
            Canvas(output).drawBitmap(source, 0f, 0f, paint)

            editedBitmap?.recycle()
            editedBitmap = output
            preview.setImageBitmap(output)
        } catch (e: Exception) {
            toast("Lỗi xử lý ảnh: ${e.message}")
        }
    }

    private fun saveEdited() {
        val bitmap = editedBitmap ?: originalBitmap ?: return

        try {
            val filename = "CART3R_${System.currentTimeMillis()}.jpg"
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

            contentResolver.openOutputStream(uri)?.use { output ->
                bitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    95,
                    output
                )
            }

            toast("Đã lưu ảnh vào Pictures/CART3R CAM")
            releaseBitmaps()
            buildCameraScreen()
        } catch (e: Exception) {
            toast("Lỗi lưu ảnh: ${e.message}")
        }
    }

    private fun releaseBitmaps() {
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
        } catch (_: Exception) {
        }
    }

    private fun toast(message: String) {
        runOnUiThread {
            Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
            ).show()
        }
    }
                  }
                  
