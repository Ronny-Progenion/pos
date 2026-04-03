package nl.tunesstore.posscan

import android.content.ActivityNotFoundException
import android.content.Intent
import android.hardware.Camera
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.WindowManager
import android.webkit.PermissionRequest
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

    private lateinit var binding: ActivityMainBinding
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraImageUri: Uri? = null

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
        setupWebView()
        setupRefresh()
        setupScannerButton()

        if (savedInstanceState != null) {
            binding.webView.restoreState(savedInstanceState)
        } else {
            binding.webView.loadUrl(BuildConfig.POS_BASE_URL)
        }
    }

    private fun setupRefresh() {
        binding.swipeRefresh.setOnRefreshListener {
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
                    // Force scanner/back camera instead of selfie camera.
                    setCameraId(0)
                        }

                        barcodeScanLauncher.launch(options)
                }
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

            override fun onPageFinished(view: WebView?, url: String?) {
                binding.swipeRefresh.isRefreshing = false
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
                    val text = if (message.isNotEmpty()) {
                        "Pagina kan niet laden: $message"
                    } else {
                        "Pagina kan niet laden. Controleer internet en URL."
                    }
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
                // Hint camera apps to use the back/scanner side camera.
                captureIntent.putExtra("android.intent.extras.CAMERA_FACING", Camera.CameraInfo.CAMERA_FACING_BACK)
                captureIntent.putExtra("android.intent.extra.USE_FRONT_CAMERA", false)
                captureIntent.putExtra("camerafacing", "back")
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
