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
fun BrowserRoute(
    modifier: Modifier = Modifier,
    vm: BrowserViewModel? = null,
) {
    val context = LocalContext.current
    val browserVm = vm ?: viewModel(factory = BrowserViewModel.factory(context))
    val state by browserVm.uiState.collectAsState()

    LaunchedEffect(Unit) { browserVm.bootstrap() }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val cb = filePathCallback
        filePathCallback = null
        if (uri != null) cb?.onReceiveValue(arrayOf(uri)) else cb?.onReceiveValue(null)
    }

    fun runJs(js: String, done: (String?) -> Unit) {
        val wv = webViewRef
        if (wv == null) {
            done(null)
            return
        }
        wv.post { wv.evaluateJavascript(js) { result -> done(result) } }
    }

    LaunchedEffect(webViewRef) {
        browserVm.jsRunner = { js, done -> runJs(js, done) }
    }

    LaunchedEffect(state.shouldLoadUrl) {
        val target = state.shouldLoadUrl ?: return@LaunchedEffect
        webViewRef?.loadUrl(target)
        browserVm.consumeLoadRequest()
    }

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("فرم نوبت IVSF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                when {
                    state.queue.isNotEmpty() ->
                        "متقاضی ${state.queueIndex + 1}/${state.queue.size}: ${state.activeProfile?.displayName ?: "—"} · snapshotها: ${state.snapshotCount}"
                    state.activeProfile != null -> "فعال: ${state.activeProfile!!.displayName}"
                    else -> "پروفایل فعال نیست"
                },
                style = MaterialTheme.typography.bodySmall,
            )

            if (state.queue.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.queue.forEachIndexed { i, p ->
                        FilterChip(
                            selected = i == state.queueIndex,
                            onClick = { browserVm.switchToIndex(i, reloadForm = false) },
                            label = { Text("${i + 1}. ${p.displayName}") },
                            enabled = !state.batchRunning,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { browserVm.prevApplicant() }, modifier = Modifier.weight(1f), enabled = !state.batchRunning) { Text("قبلی") }
                    OutlinedButton(onClick = { browserVm.nextApplicant() }, modifier = Modifier.weight(1f), enabled = !state.batchRunning) { Text("نفر بعد") }
                }
            }

            OutlinedTextField(
                value = state.url,
                onValueChange = browserVm::setUrl,
                label = { Text("آدرس") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { browserVm.requestLoad() }, modifier = Modifier.weight(1f)) { Text("بارگذاری") }
                OutlinedButton(onClick = { browserVm.activateAllProfiles() }, modifier = Modifier.weight(1f)) { Text("فعال‌سازی همه") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { browserVm.applyFill { js, done -> runJs(js, done) } },
                    modifier = Modifier.weight(1f),
                    enabled = state.activeProfile != null && !state.batchRunning,
                ) { Text("پر کردن") }
                Button(
                    onClick = { browserVm.runBatchFill { js, done -> runJs(js, done) } },
                    modifier = Modifier.weight(1f),
                    enabled = !state.batchRunning,
                ) { Text(if (state.batchRunning) "…" else "پر همه") }
            }
            Button(
                onClick = { browserVm.submitThenSolveCaptcha({ js, done -> runJs(js, done) }, clickSubmitFirst = true) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.captchaBusy && !state.batchRunning,
            ) { Text(if (state.captchaBusy) "چرخه CAPTCHA…" else "Submit + حل CAPTCHA") }
            OutlinedButton(
                onClick = { browserVm.solveCaptchaOnPage { js, done -> runJs(js, done) } },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.captchaBusy && !state.batchRunning,
            ) { Text("فقط حل CAPTCHA (بدون Submit)") }

            if (state.captchaStatus != CaptchaFlowStatus.IDLE) {
                Text(
                    "وضعیت: ${state.captchaStatus.name}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                state.captchaDetail?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }

            state.message?.let {
                Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary)
            }
            state.pageError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (state.loading || state.captchaBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Box(Modifier.fillMaxWidth().weight(1f).background(Color.White)) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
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
                            userAgentString =
                                "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) =
                                browserVm.onPageStarted()
                            override fun onPageFinished(view: WebView?, url: String?) =
                                browserVm.onPageFinished(url)
                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                if (request?.isForMainFrame == true)
                                    browserVm.onPageError("خطا: ${error?.description}")
                            }
                            @SuppressLint("WebViewClientOnReceivedSslError")
                            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                                val host = error?.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                                if (host != null && host.endsWith("gsia.gov.af")) handler?.proceed()
                                else {
                                    handler?.cancel()
                                    browserVm.onPageError("خطای SSL")
                                }
                            }
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = false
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
                                    } catch (_: Exception) {}
                                }
                                val types = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }?.toTypedArray()
                                    ?: arrayOf("image/*", "application/pdf")
                                fileChooser.launch(if (types.isEmpty()) arrayOf("*/*") else types)
                                return true
                            }
                        }
                        webViewRef = this
                        browserVm.jsRunner = { js, done -> runJs(js, done) }
                        loadUrl(DEFAULT_FORM_URL)
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { wv ->
                    webViewRef = wv
                    browserVm.jsRunner = { js, done -> runJs(js, done) }
                    state.shouldLoadUrl?.let {
                        wv.loadUrl(it)
                        browserVm.consumeLoadRequest()
                    }
                },
            )
            if (state.pageError != null && !state.loading) {
                Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.pageError!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { browserVm.requestLoad(DEFAULT_FORM_URL) }) { Text("تلاش مجدد") }
                }
            }
        }

        Text(
            "CAPTCHA بعد از Submit ظاهر می‌شود. از «Submit + حل CAPTCHA» استفاده کنید.",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply { stopLoading(); destroy() }
            webViewRef = null
        }
    }
}
