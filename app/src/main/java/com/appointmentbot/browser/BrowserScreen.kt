package com.appointmentbot.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserRoute(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: BrowserViewModel = viewModel(factory = BrowserViewModel.factory(context))
    val state by vm.uiState.collectAsState()

    LaunchedEffect(Unit) { vm.bootstrap() }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val cb = filePathCallback
        filePathCallback = null
        if (uri != null) cb?.onReceiveValue(arrayOf(uri)) else cb?.onReceiveValue(null)
    }

    LaunchedEffect(state.shouldLoadUrl) {
        val target = state.shouldLoadUrl ?: return@LaunchedEffect
        webViewRef?.loadUrl(target)
        vm.consumeLoadRequest()
    }

    fun runJs(js: String, done: (String?) -> Unit) {
        val wv = webViewRef
        if (wv == null) {
            done(null)
            return
        }
        wv.post {
            wv.evaluateJavascript(js) { result -> done(result) }
        }
    }

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("فرم نوبت IVSF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            val profileLine = when {
                state.queue.isNotEmpty() ->
                    "متقاضی ${state.queueIndex + 1}/${state.queue.size}: ${state.activeProfile?.displayName ?: "—"}"
                state.activeProfile != null ->
                    "فعال: ${state.activeProfile!!.displayName}"
                else -> "پروفایل فعال نیست — ابتدا فعال‌سازی همه"
            }
            Text(
                profileLine,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.activeProfile == null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
            )

            if (state.queue.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.queue.forEachIndexed { i, p ->
                        FilterChip(
                            selected = i == state.queueIndex,
                            onClick = { vm.switchToIndex(i, reloadForm = true) },
                            label = { Text("${i + 1}. ${p.displayName}") },
                            enabled = !state.batchRunning,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { vm.prevApplicant() },
                        modifier = Modifier.weight(1f),
                        enabled = !state.batchRunning && state.queueIndex > 0,
                    ) { Text("قبلی") }
                    OutlinedButton(
                        onClick = { vm.nextApplicant() },
                        modifier = Modifier.weight(1f),
                        enabled = !state.batchRunning && state.queueIndex < state.queue.lastIndex,
                    ) { Text("نفر بعد") }
                }
            }

            OutlinedTextField(
                value = state.url,
                onValueChange = vm::setUrl,
                label = { Text("آدرس") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { vm.requestLoad() }, modifier = Modifier.weight(1f)) {
                    Text("بارگذاری")
                }
                OutlinedButton(
                    onClick = { vm.activateAllProfiles() },
                    modifier = Modifier.weight(1f),
                    enabled = !state.batchRunning,
                ) { Text("فعال‌سازی همه") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { vm.applyFill { js, done -> runJs(js, done) } },
                    modifier = Modifier.weight(1f),
                    enabled = state.activeProfile != null && !state.batchRunning,
                ) { Text("پر کردن") }
                Button(
                    onClick = {
                        vm.runBatchFill(
                            onJs = { js, done -> runJs(js, done) },
                            onNeedReload = { /* requestLoad already called in VM */ },
                        )
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !state.batchRunning,
                ) { Text(if (state.batchRunning) "…" else "پر همه") }
            }

            Button(
                onClick = { vm.solveCaptchaOnPage { js, done -> runJs(js, done) } },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.captchaBusy && !state.batchRunning,
            ) {
                Text(if (state.captchaBusy) "در حال حل CAPTCHA…" else "حل CAPTCHA با CapMonster")
            }

            state.message?.let {
                Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary)
            }
            state.pageError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (state.loading || state.captchaBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.White),
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(android.graphics.Color.WHITE)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            allowFileAccess = true
                            allowContentAccess = true
                            loadsImagesAutomatically = true
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            setSupportZoom(true)
                            cacheMode = WebSettings.LOAD_DEFAULT
                            userAgentString =
                                "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 " +
                                    "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                vm.onPageStarted()
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                vm.onPageFinished(url)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    vm.onPageError("خطا: ${error?.description ?: "نامشخص"}")
                                }
                            }

                            @SuppressLint("WebViewClientOnReceivedSslError")
                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?,
                            ) {
                                val host = error?.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                                if (host != null && host.endsWith("gsia.gov.af")) {
                                    handler?.proceed()
                                } else {
                                    handler?.cancel()
                                    vm.onPageError("خطای SSL")
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean = false
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallbackParam: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?,
                            ): Boolean {
                                filePathCallback?.onReceiveValue(null)
                                filePathCallback = filePathCallbackParam
                                val docUri = state.tazkiraUri
                                if (!docUri.isNullOrBlank()) {
                                    try {
                                        filePathCallback?.onReceiveValue(arrayOf(Uri.parse(docUri)))
                                        filePathCallback = null
                                        return true
                                    } catch (_: Exception) { }
                                }
                                val types = fileChooserParams?.acceptTypes
                                    ?.filter { it.isNotBlank() }
                                    ?.toTypedArray()
                                    ?: arrayOf("image/*", "application/pdf")
                                fileChooser.launch(if (types.isEmpty()) arrayOf("*/*") else types)
                                return true
                            }

                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                if (newProgress >= 100) vm.setLoading(false)
                            }
                        }
                        webViewRef = this
                        loadUrl(DEFAULT_FORM_URL)
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { wv ->
                    webViewRef = wv
                    val pending = state.shouldLoadUrl
                    if (pending != null) {
                        wv.loadUrl(pending)
                        vm.consumeLoadRequest()
                    }
                },
            )

            if (state.pageError != null && !state.loading) {
                Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(state.pageError!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { vm.requestLoad(DEFAULT_FORM_URL) }) { Text("تلاش مجدد") }
                }
            }
        }

        Text(
            "۱) فعال‌سازی همه  ۲) پر کردن  ۳) Submit در سایت  ۴) حل CAPTCHA با CapMonster  ۵) نفر بعد",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }
}
