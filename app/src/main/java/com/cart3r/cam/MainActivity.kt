
package com.cart3r.cam

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.DngCreator
import android.media.Image
import android.media.ImageReader
import android.net.Uri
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private lateinit var root: FrameLayout
    private lateinit var texture: TextureView
    private lateinit var cameraManager: CameraManager

    private var cameraDevice: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewRequest: CaptureRequest.Builder? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var cameraHandler: Handler? = null
    private var thread: HandlerThread? = null

    private var characteristics: CameraCharacteristics? = null
    private var captureResult: TotalCaptureResult? = null
    private var pendingRaw: Image? = null

    private var jpegSize: android.util.Size? = null
    private var rawSize: android.util.Size? = null
    private var resolution = "12MP"
    private var rawMode = "JPEG + RAW"
    private var aspect = "4:3"
    private var watermark = true
    private var busy = false

    private var originalBitmap: Bitmap? = null
    private var editedBitmap: Bitmap? = null
    private var currentPhotoFile: File? = null

    private var saturation = 100
    private var contrast = 100
    private var exposure = 0
    private var temperature = 0

    private val cameraPermission = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
        startThread()
        buildCameraScreen()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            openCamera()
        } else {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.CAMERA), cameraPermission
            )
        }
    }

    private fun startThread() {
        thread = HandlerThread("CART3R-Camera").also { it.start() }
        cameraHandler = Handler(thread!!.looper)
    }

    private fun buildCameraScreen() {
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        texture = TextureView(this)
        root.addView(texture, FrameLayout.LayoutParams(-1, -1))

        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surface: SurfaceTexture, width: Int, height: Int
            ) {
                openCamera()
            }

            override fun onSurfaceTextureSizeChanged(
                surface: SurfaceTexture, width: Int, height: Int
            ) {}

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 8, 12, 8)
            setBackgroundColor(0x99000000.toInt())
        }

        val title = TextView(this).apply {
            text = "CART3R CAM"
            textSize = 18f
            setTextColor(Color.WHITE)
        }
        top.addView(title, LinearLayout.LayoutParams(0, 48, 1f))
        top.addView(btn("ĐỘ PHÂN GIẢI") { chooseResolution() })
        top.addView(btn("RAW") { chooseRaw() })

        root.addView(top, FrameLayout.LayoutParams(-1, 58, Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(8, 10, 8, 20)
            setBackgroundColor(0xDD000000.toInt())
        }

        val tools = LinearLayout(this).apply { gravity = Gravity.CENTER }
        tools.addView(btn("TỶ LỆ") { chooseAspect() })
        tools.addView(btn("WATERMARK") {
            watermark = !watermark
            toast("Watermark: ${if (watermark) "BẬT" else "TẮT"}")
        })
        tools.addView(btn("THƯ VIỆN") { openGallery() })
        bottom.addView(tools)

        val shutter = Button(this).apply {
            text = "●"
            textSize = 32f
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                0xFF28C76F.toInt()
            )
            setOnClickListener { takePhoto() }
        }

        bottom.addView(shutter, LinearLayout.LayoutParams(82, 76))
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        setContentView(root)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    private fun btn(text: String, action: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            textSize = 10f
            isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(0xFF292D2B.toInt())
            setOnClickListener { action() }
        }
    }

    private fun openCamera() {
        if (!texture.isAvailable) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) return

        try {
            val id = cameraManager.cameraIdList.firstOrNull {
                cameraManager.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: return

            characteristics = cameraManager.getCameraCharacteristics(id)
            configureSizes()

            cameraManager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    runOnUiThread { toast("Lỗi mở camera: $error") }
                }
            }, cameraHandler)

        } catch (e: Exception) {
            toast("Không mở được camera: ${e.message}")
        }
    }

    private fun configureSizes() {
        val map = characteristics?.get(
            CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP
        ) ?: return

        val sizes = map.getOutputSizes(ImageFormat.JPEG)?.toList() ?: emptyList()

        fun megapixels(s: android.util.Size): Double =
            s.width.toDouble() * s.height / 1_000_000.0

        val target = if (resolution == "50MP") 50.0 else 12.0
        val suitable = sizes.filter {
            if (resolution == "50MP") megapixels(it) >= 45.0
            else megapixels(it) in 10.0..16.0
        }

        jpegSize = suitable.minByOrNull { abs(megapixels(it) - target) }
            ?: sizes.maxByOrNull { megapixels(it) }

        val rawSizes = map.getOutputSizes(ImageFormat.RAW_SENSOR)?.toList()
            ?: emptyList()

        rawSize = rawSizes.maxByOrNull {
            it.width.toLong() * it.height
        }
    }

    private fun createSession() {
        val device = cameraDevice ?: return
        val st = texture.surfaceTexture ?: return
        val size = jpegSize ?: return

        try {
            st.setDefaultBufferSize(size.width, size.height)
            val previewSurface = Surface(st)

            jpegReader?.close()
            jpegReader = ImageReader.newInstance(
                size.width, size.height, ImageFormat.JPEG, 2
            )

            jpegReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)

                    val file = File(cacheDir, "cart3r_preview.jpg")
                    FileOutputStream(file).use { it.write(bytes) }

                    runOnUiThread { showReview(file) }
                } finally {
                    image.close()
                }
            }, cameraHandler)

            val surfaces = mutableListOf(previewSurface, jpegReader!!.surface)

            val rawSupported = characteristics?.get(
                CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES
            )?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true

            if (rawMode != "JPEG" && rawSupported && rawSize != null) {
                rawReader?.close()
                rawReader = ImageReader.newInstance(
                    rawSize!!.width,
                    rawSize!!.height,
                    ImageFormat.RAW_SENSOR,
                    2
                )
                rawReader?.setOnImageAvailableListener({ reader ->
                    val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                    synchronized(this) {
                        pendingRaw?.close()
                        pendingRaw = image
                        savePendingRaw()
                    }
                }, cameraHandler)
                surfaces.add(rawReader!!.surface)
            }

            device.createCaptureSession(
                surfaces,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s: CameraCaptureSession) {
                        session = s
                        try {
                            val builder = device.createCaptureRequest(
                                CameraDevice.TEMPLATE_PREVIEW
                            )
                            builder.addTarget(previewSurface)
                            builder.set(
                                CaptureRequest.CONTROL_MODE,
                                CameraMetadata.CONTROL_MODE_AUTO
                            )
                            previewRequest = builder
                            s.setRepeatingRequest(builder.build(), null, cameraHandler)
                        } catch (e: Exception) {
                            runOnUiThread { toast("Lỗi preview: ${e.message}") }
                        }
                    }

                    override fun onConfigureFailed(s: CameraCaptureSession) {
                        runOnUiThread { toast("Không cấu hình được camera session.") }
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            toast("Lỗi tạo camera: ${e.message}")
        }
    }

    private fun chooseResolution() {
        val options = arrayOf("12MP", "50MP")
        AlertDialog.Builder(this)
            .setTitle("Độ phân giải")
            .setSingleChoiceItems(options, options.indexOf(resolution)) { dialog, which ->
                resolution = options[which]
                configureSizes()
                dialog.dismiss()
                createSession()
                toast("Đã chọn $resolution. Kiểm tra kích thước camera thực tế.")
            }.show()
    }

    private fun chooseRaw() {
        val options = arrayOf("JPEG", "RAW DNG", "JPEG + RAW")
        AlertDialog.Builder(this)
            .setTitle("Định dạng ảnh")
            .setSingleChoiceItems(options, options.indexOf(rawMode)) { dialog, which ->
                rawMode = options[which]
                dialog.dismiss()
                createSession()
                toast("Định dạng: $rawMode")
            }.show()
    }

    private fun takePhoto() {
        if (busy) return
        val device = cameraDevice ?: return
        val s = session ?: return
        val reader = jpegReader ?: return

        busy = true
        captureResult = null

        try {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            builder.addTarget(reader.surface)
            builder.set(
                CaptureRequest.CONTROL_MODE,
                CameraMetadata.CONTROL_MODE_AUTO
            )
            builder.set(
                CaptureRequest.JPEG_QUALITY,
                98.toByte()
            )

            val rawActive = rawMode != "JPEG" && rawReader != null
            if (rawActive) builder.addTarget(rawReader!!.surface)

            s.capture(
                builder.build(),
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        captureResult = result
                        synchronized(this@MainActivity) { savePendingRaw() }
                        runOnUiThread { toast("Đã chụp ảnh") }
                    }

                    override fun onCaptureFailed(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        failure: CaptureFailure
                    ) {
                        runOnUiThread {
                            busy = false
                            toast("Chụp ảnh thất bại.")
                        }
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            busy = false
            toast("Lỗi chụp: ${e.message}")
        }
    }

    @Synchronized
    private fun savePendingRaw() {
        val image = pendingRaw ?: return
        val result = captureResult ?: return
        val chars = characteristics ?: return

        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "CART3R_${stamp()}.dng")
                put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CART3R CAM")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            )

            if (uri != null) {
                contentResolver.openOutputStream(uri)?.use { output ->
                    DngCreator(chars, result).use { creator ->
                        creator.writeImage(output, image)
                    }
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    val done = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    contentResolver.update(uri, done, null, null)
                }
                runOnUiThread { toast("Đã lưu RAW DNG") }
            }
        } catch (e: Exception) {
            runOnUiThread { toast("Không lưu được RAW: ${e.message}") }
        } finally {
            image.close()
            pendingRaw = null
        }
    }

    private fun showReview(file: File) {
        busy = false
        currentPhotoFile = file

        originalBitmap?.recycle()
        editedBitmap?.recycle()

        originalBitmap = BitmapFactory.decodeFile(file.absolutePath)
        if (originalBitmap == null) {
            toast("Không đọc được ảnh vừa chụp.")
            return
        }

        saturation = 100
        contrast = 100
        exposure = 0
        temperature = 0

        val image = ImageView(this).apply {
            setImageBitmap(originalBitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 8, 16, 8)
            setBackgroundColor(0xFF171717.toInt())
        }

        val controls = listOf(
            Triple("Bão hòa", 0, 200),
            Triple("Tương phản", 0, 200),
            Triple("Phơi sáng", -100, 100),
            Triple("Nhiệt độ màu", -100, 100)
        )

        controls.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            val label = TextView(this).apply {
                text = "${item.first}: 100"
                setTextColor(Color.WHITE)
            }
            val seek = SeekBar(this).apply {
                max = item.third - item.second
                progress = 100.coerceIn(0, max)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        bar: SeekBar?, value: Int, fromUser: Boolean
                    ) {
                        if (!fromUser) return
                        val actual = value + item.second
                        label.text = "${item.first}: $actual"
                        when (item.first) {
                            "Bão hòa" -> saturation = actual
                            "Tương phản" -> contrast = actual
                            "Phơi sáng" -> exposure = actual
                            "Nhiệt độ màu" -> temperature = actual
                        }
                        renderEdited(image)
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            }
            row.addView(label)
            row.addView(seek)
            panel.addView(row)
        }

        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER }
        actions.addView(btn("ĐẶT LẠI") {
            saturation = 100
            contrast = 100
            exposure = 0
            temperature = 0
            renderEdited(image)
        })
        actions.addView(btn("CHỤP LẠI") {
            originalBitmap?.recycle()
            originalBitmap = null
            root.removeAllViews()
            buildCameraScreen()
            openCamera()
        })
        actions.addView(btn("LƯU JPEG") { saveEdited() })

        panel.addView(actions)

        val review = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        review.addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
        review.addView(ScrollView(this).apply { addView(panel) },
            LinearLayout.LayoutParams(-1, dp(310)))

        setContentView(review)
    }

    
private fun renderEdited(image: ImageView) {
    val source = originalBitmap ?: return

    val matrix = ColorMatrix()
    matrix.setSaturation(saturation / 100f)

    val c = contrast / 100f
    val offset = 128f * (1f - c) + exposure * 1.25f

    val contrastMatrix = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, offset + temperature * 0.35f,
            0f, c, 0f, 0f, offset,
            0f, 0f, c, 0f, offset - temperature * 0.35f,
            0f, 0f, 0f, 1f, 0f
        )
    )

    matrix.postConcat(contrastMatrix)

    val result = Bitmap.createBitmap(
        source.width,
        source.height,
        Bitmap.Config.ARGB_8888
    )

    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.colorFilter = ColorMatrixColorFilter(matrix)
    canvas.drawBitmap(source, 0f, 0f, paint)

    editedBitmap?.recycle()
    editedBitmap = result
    image.setImageBitmap(result)
}

private fun saveEdited() {
    val bitmap = editedBitmap ?: originalBitmap ?: return

    val output = Bitmap.createBitmap(
        bitmap.width,
        bitmap.height,
        Bitmap.Config.ARGB_8888
    )

    Canvas(output).drawBitmap(bitmap, 0f, 0f, null)

    if (watermark) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (output.width * 0.035f).coerceIn(22f, 58f)
            typeface = Typeface.create(
                "sans-serif-medium",
                Typeface.BOLD
            )
            setShadowLayer(5f, 1f, 2f, Color.BLACK)
        }

        Canvas(output).drawText(
            "CART3R CAM",
            output.width * 0.04f,
            output.height * 0.95f,
            paint
        )
    }

    try {
        val values = ContentValues().apply {
            put(
                MediaStore.Images.Media.DISPLAY_NAME,
                "CART3R_${stamp()}.jpg"
            )
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")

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
        ) ?: throw Exception("Không tạo được tệp ảnh")

        contentResolver.openOutputStream(uri)?.use {
            output.compress(Bitmap.CompressFormat.JPEG, 96, it)
        }

        if (Build.VERSION.SDK_INT >= 29) {
            val done = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            contentResolver.update(uri, done, null, null)
        }

        toast("Đã lưu JPEG vào Pictures/CART3R CAM")

        output.recycle()
        editedBitmap?.recycle()
        originalBitmap?.recycle()

        editedBitmap = null
        originalBitmap = null

        setContentView(root)
        openCamera()

    } catch (e: Exception) {
        output.recycle()
        toast("Lỗi lưu ảnh: ${e.message}")
    }
}

private fun chooseAspect() {
    val options = arrayOf("4:3", "16:9", "1:1", "3:4", "9:16")

    AlertDialog.Builder(this)
        .setTitle("Tỷ lệ ảnh")
        .setSingleChoiceItems(
            options,
            options.indexOf(aspect)
        ) { dialog, which ->
            aspect = options[which]
            dialog.dismiss()
        }
        .show()
}

private fun openGallery() {
    try {
        startActivity(
            android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            )
        )
    } catch (_: Exception) {
        toast("Không mở được thư viện.")
    }
}

private fun stamp(): String =
    java.text.SimpleDateFormat(
        "yyyyMMdd_HHmmss_SSS",
        Locale.US
    ).format(java.util.Date())

private fun dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

private fun toast(message: String) {
    Toast.makeText(
        this,
        message,
        Toast.LENGTH_SHORT
    ).show()
}

override fun onRequestPermissionsResult(
    requestCode: Int,
    permissions: Array<out String>,
    grantResults: IntArray
) {
    super.onRequestPermissionsResult(
        requestCode,
        permissions,
        grantResults
    )

    if (
        requestCode == cameraPermission &&
        grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
    ) {
        openCamera()
    } else {
        toast("Ứng dụng cần quyền camera.")
    }
}

override fun onDestroy() {
    try {
        session?.close()
        cameraDevice?.close()
        jpegReader?.close()
        rawReader?.close()
        pendingRaw?.close()
        thread?.quitSafely()
    } catch (_: Exception) {
    }

    super.onDestroy()
}
}
