package br.com.fecomerciope.hubdocomercio

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var backButton: ImageButton
    private lateinit var errorView: LinearLayout
    private lateinit var retryButton: Button

    private var hasMainFrameError = false

    companion object {
        private const val HOME_URL = "https://hubdocomercio.com.br/"
        private const val ALLOWED_HOST = "hubdocomercio.com.br"
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val rootContainer = findViewById<View>(R.id.rootContainer)
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }

        webView = findViewById(R.id.webView)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        progressBar = findViewById(R.id.progressBar)
        backButton = findViewById(R.id.backButton)
        errorView = findViewById(R.id.errorView)
        retryButton = findViewById(R.id.retryButton)

        configureWebView()
        configureSwipeRefresh()
        configureBackNavigation()

        backButton.setOnClickListener {
            if (webView.canGoBack()) {
                webView.goBack()
            } else {
                webView.loadUrl(HOME_URL)
            }
        }

        retryButton.setOnClickListener {
            loadHomeOrReload()
        }

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
            updateBackButtonVisibility(webView.url)
        } else {
            loadHomeOrReload()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        webView.scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        webView.isHorizontalScrollBarEnabled = false

        webView.settings.apply {
            textZoom = 100
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
            builtInZoomControls = false
            layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
            userAgentString = userAgentString.replace("; wv", "")
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                val host = uri.host?.lowercase().orEmpty()

                val isHttp = scheme == "http" || scheme == "https"
                val isInternalHost = host == ALLOWED_HOST || host.endsWith(".$ALLOWED_HOST")

                if (isHttp && isInternalHost) {
                    return false
                }

                openExternalUri(uri)
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                hasMainFrameError = false
                errorView.visibility = View.GONE
                webView.visibility = View.VISIBLE
                updateBackButtonVisibility(url)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                updateBackButtonVisibility(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefresh.isRefreshing = false
                progressBar.visibility = View.GONE
                if (!hasMainFrameError) {
                    errorView.visibility = View.GONE
                    webView.visibility = View.VISIBLE
                }
                updateBackButtonVisibility(url)
                injectSidebarEnhancements(view)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    showErrorState()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                }
            }
        }

        webView.setDownloadListener(DownloadListener { url, _, _, _, _ ->
            if (!url.isNullOrBlank()) {
                openExternalUri(Uri.parse(url))
            }
        })
    }

    private fun updateBackButtonVisibility(currentUrl: String?) {
        val urlLower = currentUrl?.lowercase().orEmpty()
        val isAuthRoute = urlLower.contains("cadastro") ||
            urlLower.contains("login") ||
            urlLower.contains("register")
        backButton.visibility = if (webView.canGoBack() || isAuthRoute) View.VISIBLE else View.GONE
    }

    private fun injectSidebarEnhancements(view: WebView?) {
        val js = """
            (function() {
                if (!document.getElementById('hub-app-ux')) {
                    var style = document.createElement('style');
                    style.id = 'hub-app-ux';
                    style.textContent =
                        'aside a, nav a, [class*="sidebar"] a, [class*="menu"] a, [class*="drawer"] a, ' +
                        'aside button, [class*="sidebar"] button {' +
                        '  transition: background-color 0.15s ease, transform 0.1s ease, opacity 0.15s ease;' +
                        '  -webkit-tap-highlight-color: rgba(0, 74, 141, 0.12);' +
                        '}' +
                        'aside a:active, nav a:active, [class*="sidebar"] a:active, [class*="menu"] a:active, ' +
                        '[class*="drawer"] a:active, aside button:active, [class*="sidebar"] button:active {' +
                        '  background-color: rgba(0, 74, 141, 0.14) !important;' +
                        '  transform: scale(0.98);' +
                        '}' +
                        '.hub-app-nav-active {' +
                        '  background-color: rgba(0, 74, 141, 0.14) !important;' +
                        '  color: #004A8D !important;' +
                        '  font-weight: 700 !important;' +
                        '  border-radius: 8px;' +
                        '}';
                    document.head.appendChild(style);
                }

                var normalize = function(path) {
                    if (!path) return '/';
                    return path.length > 1 ? path.replace(/\/+$/, '') : path;
                };
                var currentHref = normalize(window.location.href.split('#')[0].split('?')[0]);
                var currentPath = normalize(window.location.pathname);

                var links = document.querySelectorAll(
                    'aside a[href], nav a[href], [class*="sidebar"] a[href], [class*="menu"] a[href], [class*="drawer"] a[href]'
                );
                for (var i = 0; i < links.length; i++) {
                    var link = links[i];
                    link.classList.remove('hub-app-nav-active');
                    try {
                        var url = new URL(link.getAttribute('href'), window.location.origin);
                        var linkHref = normalize(url.href.split('#')[0].split('?')[0]);
                        var linkPath = normalize(url.pathname);
                        if (linkHref === currentHref || linkPath === currentPath) {
                            link.classList.add('hub-app-nav-active');
                        }
                    } catch (e) {}
                }
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    private fun configureSwipeRefresh() {
        swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            webView.scrollY > 0
        }
        swipeRefresh.setOnRefreshListener {
            if (!isNetworkAvailable()) {
                swipeRefresh.isRefreshing = false
                showErrorState()
            } else if (webView.url.isNullOrBlank()) {
                webView.loadUrl(HOME_URL)
            } else {
                webView.reload()
            }
        }
    }

    private fun configureBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun loadHomeOrReload() {
        if (!isNetworkAvailable()) {
            showErrorState()
            return
        }
        errorView.visibility = View.GONE
        webView.visibility = View.VISIBLE
        if (webView.url.isNullOrBlank()) {
            webView.loadUrl(HOME_URL)
        } else {
            webView.reload()
        }
    }

    private fun showErrorState() {
        hasMainFrameError = true
        swipeRefresh.isRefreshing = false
        progressBar.visibility = View.GONE
        webView.visibility = View.GONE
        errorView.visibility = View.VISIBLE
    }

    private fun openExternalUri(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            // Ignora caso não haja app compatível instalado no dispositivo.
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }
}
