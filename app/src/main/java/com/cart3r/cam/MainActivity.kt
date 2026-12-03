package com.cart3r.cam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var captureButton: Button
    private lateinit var switchButton: Button
    private lateinit var statusText: TextView

    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var isFrontCamera = false
    private var isSwitching = false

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
            setBackgroundColor(android.graphics.Color.BLACK)
        }

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }

        root.addView(previewView, FrameLayout.LayoutParams(
            -1, -1
        ))

        statusText = TextView(this).apply {
            text = "CART3R CAM"
            textSize = 14f
            setTextColor(-1)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(0x66000000)
        }

        root.addView(statusText, FrameLayout.LayoutParams(
            -2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(22) })

        switchButton = Button(this).apply {
            text = "ĐỔI CAM ↻"
            isAllCaps = false
            setOnClickListener { switchCamera() }
            isEnabled = false
        }

        root.addView(switchButton, FrameLayout.LayoutParams(
            dp(125), dp(48), Gravity.TOP or Gravity.END
        ).apply {
topMargin = dp(82)
            marginEnd = dp(12)
        })

        captureButton = Button(this).apply {
            text = "CHỤP ẢNH"
            isAllCaps = false
            setTextColor(android.graphics.Color.BLACK)
            setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(0xFFD7FF3F.toInt())
            )
            setOnClickListener { takePhoto() }
            isEnabled = false
        }

        root.addView(captureButton, FrameLayout.LayoutParams(
            dp(190), dp(58), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(36) })

        setContentView(root)
    }

    private fun startCamera() {
        statusText.text = "Đang khởi động..."
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            try {
                cameraProvider = future.get()
                bindCamera()
            } catch (e: Exception) {
                statusText.text = "Lỗi camera: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        isSwitching = true
        captureButton.isEnabled = false
        switchButton.isEnabled = false

        try {
            val selector = if (isFrontCamera)
                CameraSelector.DEFAULT_FRONT_CAMERA
            else
                CameraSelector.DEFAULT_BACK_CAMERA

            if (!provider.hasCamera(selector)) {
                statusText.text = "Camera không khả dụng"
                return
            }

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            provider.unbindAll()
            provider.bindToLifecycle(
                this, selector, preview, capture
            )

            imageCapture = capture
            statusText.text = if (isFrontCamera)
                "CART3R CAM • CAMERA TRƯỚC"
            else
                "CART3R CAM • CAMERA SAU"

            captureButton.isEnabled = true
            switchButton.isEnabled = true

        } catch (e: Exception) {
            statusText.text = "Không thể mở camera: ${e.message}"
        } finally {
            isSwitching = false
            switchButton.isEnabled = true
        }
    }

    private fun switchCamera() {
        if (isSwitching) return

        val provider = cameraProvider ?: return
        val nextFront = !isFrontCamera

        val selector = if (nextFront)
            CameraSelector.DEFAULT_FRONT_CAMERA
        else
            CameraSelector.DEFAULT_BACK_CAMERA

        try {
            if (!provider.hasCamera(selector)) {
                Toast.makeText(
                    this, "Camera không khả dụng",
Toast.LENGTH_SHORT
                ).show()
                return
            }

            isFrontCamera = nextFront
            bindCamera()

        } catch (e: Exception) {
            Toast.makeText(
                this, "Lỗi đổi camera: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        captureButton.isEnabled = false

        val values = ContentValues().apply {
            put(
                MediaStore.Images.Media.DISPLAY_NAME,
                "CART3R_${System.currentTimeMillis()}.jpg"
            )
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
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
                    captureButton.isEnabled = true
                    Toast.makeText(
                        this@MainActivity,
                        "Đã lưu ảnh!",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                override fun onError(error: ImageCaptureException) {
                    captureButton.isEnabled = true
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
