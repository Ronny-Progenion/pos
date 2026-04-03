package nl.tunesstore.posscan

import android.content.ActivityNotFoundException
import android.content.Intent
import android.hardware.Camera
import android.net.http.SslError
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import nl.tunesstore.posscan.databinding.ActivityMainBinding
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        private const val PREFS_NAME = "pos_scan_prefs"
        private const val PREF_CAMERA_ID = "preferred_scanner_camera_id"
    }

    private lateinit var binding: ActivityMainBinding
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraImageUri: Uri? = null
    private var preferredScannerCameraId: Int = 0
    private var availableCameraCount: Int = 0

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = filePathCallback ?: return@registerForActivityResult

            val uris: Array<Uri>? = when {
                result.resultCode != RESULT_OK -> null
                result.data?.data != null -> arrayOf(result.data!!.data!!)
                cameraImageUri != null -> arrayOf(cameraImageUri!!)
                else -> null
            }

            callback.onReceiveValue(uris)
            filePathCallback = null
            cameraImageUri = null
        }

    private val barcodeScanLauncher = registerForActivityResult(ScanContract()) { result ->
        val content = result.contents?.trim()
        if (content.isNullOrEmpty()) {
            return@registerForActivityResult
        }

        injectBarcodeInWebView(content)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Handheld-friendly default: keep the scanner screen active while in use.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableImmersiveMode()
        setupErrorActions()
        setupWebView()
        setupRefresh()
        setupScannerButton()

        availableCameraCount = try {
            Camera.getNumberOfCameras().coerceAtLeast(1)
        } catch (_: Exception) {
            1
        }
        preferredScannerCameraId = loadPreferredCameraId()

        if (savedInstanceState != null) {
            binding.webView.restoreState(savedInstanceState)
        } else {
            binding.webView.loadUrl(BuildConfig.POS_BASE_URL)
        }
    }

    private fun setupRefresh() {
        binding.swipeRefresh.setOnRefreshListener {
            hideError()
            showLoading()
            binding.webView.reload()
        }
    }

    private fun setupScannerButton() {
        binding.btnScan.setOnClickListener {
            val options = ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.PRODUCT_CODE_TYPES)
                setPrompt(getString(R.string.scan_prompt))
                setBeepEnabled(false)
                setOrientationLocked(true)
                setBarcodeImageEnabled(false)
                setCameraId(preferredScannerCameraId)
            }

            barcodeScanLauncher.launch(options)
        }

        binding.btnScan.setOnLongClickListener {
            cycleScannerCamera()
            true
        }
    }

    private fun cycleScannerCamera() {
        if (availableCameraCount <= 1) {
            Toast.makeText(this, "Slechts 1 camera gevonden", Toast.LENGTH_SHORT).show()
            return
        }

        preferredScannerCameraId = (preferredScannerCameraId + 1) % availableCameraCount
        savePreferredCameraId(preferredScannerCameraId)
        Toast.makeText(
            this,
            "Scanner camera ingesteld op ID ${preferredScannerCameraId}",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun injectBarcodeInWebView(barcode: String) {
        val js = """
                        (function(code){
                            var ids = ['eanInput', 'inp-scan', 'inp-cart'];
                            var el = document.activeElement;
                            if (!(el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA'))) {
                                for (var i = 0; i < ids.length; i++) {
                                    var byId = document.getElementById(ids[i]);
                                    if (byId) {
                                        el = byId;
                                        break;
                                    }
                                }
                            }
                            if (!el) {
                                el = document.querySelector('input[type="text"], input[inputmode], textarea');
                            }
                            if (!el) {
                                return false;
                            }
                            el.focus();
                            el.value = code;
                            el.dispatchEvent(new Event('input', { bubbles: true }));
                            el.dispatchEvent(new Event('change', { bubbles: true }));
                            var ev = { key: 'Enter', code: 'Enter', which: 13, keyCode: 13, bubbles: true };
                            el.dispatchEvent(new KeyboardEvent('keydown', ev));
                            el.dispatchEvent(new KeyboardEvent('keyup', ev));
                            return true;
                        })(%s);
                """.trimIndent().format(JSONObject.quote(barcode))

        binding.webView.evaluateJavascript(js) { result ->
            if (result != "true") {
                Toast.makeText(this, getString(R.string.scan_inject_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupErrorActions() {
        binding.btnRetry.setOnClickListener {
            hideError()
            showLoading()
            binding.webView.reload()
        }

        binding.btnOpenInBrowser.setOnClickListener {
            val currentUrl = binding.webView.url ?: BuildConfig.POS_BASE_URL
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
        }
    }

    private fun setupWebView() {
        val webView = binding.webView

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = true
        webView.settings.mediaPlaybackRequiresUserGesture = false
        webView.settings.loadsImagesAutomatically = true
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
        webView.settings.builtInZoomControls = false
        webView.settings.displayZoomControls = false
        webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val target = request?.url ?: return false
                val host = target.host ?: return false

                // Keep TunesStore URLs inside app; open others externally.
                return if (host.endsWith("tunesstore.nl")) {
                    false
                } else {
                    startActivity(Intent(Intent.ACTION_VIEW, target))
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                showLoading()
                hideError()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                binding.swipeRefresh.isRefreshing = false
                hideLoading()
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: android.webkit.WebResourceResponse?
            ) {
                super.onReceivedHttpError(view, request, errorResponse)
                if (request?.isForMainFrame == true) {
                    val code = errorResponse?.statusCode
                    showError("HTTP fout ${code ?: "onbekend"}")
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                super.onReceivedSslError(view, handler, error)
                handler?.cancel()
                showError("SSL fout. Controleer certificaat of datum/tijd van het toestel.")
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    binding.swipeRefresh.isRefreshing = false
                    val message = error?.description?.toString()?.trim().orEmpty()
                    val text = if (message.isNotEmpty()) message else getString(R.string.generic_load_error)
                    showError(text)
                    Toast.makeText(this@MainActivity, text, Toast.LENGTH_LONG).show()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                val resources = request?.resources ?: return
                val allowed = resources.filter { it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }
                if (allowed.isEmpty()) {
                    request.deny()
                    return
                }
                request.grant(allowed.toTypedArray())
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback

                val captureIntent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                val imageUri = createImageUri()
                cameraImageUri = imageUri
                captureIntent.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, imageUri)
                // Hint camera apps to use front/scanner side camera.
                captureIntent.putExtra("android.intent.extras.CAMERA_FACING", Camera.CameraInfo.CAMERA_FACING_FRONT)
                captureIntent.putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                captureIntent.putExtra("camerafacing", "front")
                captureIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                captureIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                val pickerIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf"))
                }

                val chooser = Intent(Intent.ACTION_CHOOSER).apply {
                    putExtra(Intent.EXTRA_INTENT, pickerIntent)
                    putExtra(Intent.EXTRA_TITLE, getString(R.string.file_chooser_title))
                    putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(captureIntent))
                }

                return try {
                    fileChooserLauncher.launch(chooser)
                    true
                } catch (_: ActivityNotFoundException) {
                    this@MainActivity.filePathCallback = null
                    cameraImageUri = null
                    false
                }
            }
        }
    }

    private fun createImageUri(): Uri {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val imageFile = File.createTempFile(
            "POS_SCAN_${timeStamp}_",
            ".jpg",
            getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        )

        return FileProvider.getUriForFile(
            this,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            imageFile
        )
    }

    private fun resolvePreferredScannerCameraId(): Int {
        val cameraCount = try {
            Camera.getNumberOfCameras()
        } catch (_: Exception) {
            return 0
        }

        if (cameraCount <= 0) {
            return 0
        }

        var firstBackCamera: Int? = null
        for (cameraId in 0 until cameraCount) {
            val cameraInfo = Camera.CameraInfo()
            try {
                Camera.getCameraInfo(cameraId, cameraInfo)
            } catch (_: Exception) {
                continue
            }

            if (cameraInfo.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
                return cameraId
            }

            if (firstBackCamera == null && cameraInfo.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
                firstBackCamera = cameraId
            }
        }

        return firstBackCamera ?: 0
    }

    private fun loadPreferredCameraId(): Int {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val stored = prefs.getInt(PREF_CAMERA_ID, -1)
        if (stored in 0 until availableCameraCount) {
            return stored
        }

        val resolved = resolvePreferredScannerCameraId()
        savePreferredCameraId(resolved)
        return resolved
    }

    private fun savePreferredCameraId(cameraId: Int) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        prefs.edit().putInt(PREF_CAMERA_ID, cameraId).apply()
    }

    private fun showLoading() {
        binding.loadingOverlay.visibility = View.VISIBLE
    }

    private fun hideLoading() {
        binding.loadingOverlay.visibility = View.GONE
    }

    private fun showError(message: String) {
        hideLoading()
        binding.errorMessage.text = message
        binding.errorCard.visibility = View.VISIBLE
    }

    private fun hideError() {
        binding.errorCard.visibility = View.GONE
    }

    private fun enableImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enableImmersiveMode()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (binding.webView.canGoBack()) {
            binding.webView.goBack()
            return
        }
        super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.webView.saveState(outState)
    }

    override fun onDestroy() {
        binding.webView.destroy()
        super.onDestroy()
    }
}
