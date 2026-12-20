package com.appointmentbot.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.http.SslError
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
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

    // Auto-load when ViewModel requests a URL (first open + دکمه بارگذاری)
    LaunchedEffect(state.shouldLoadUrl) {
        val target = state.shouldLoadUrl ?: return@LaunchedEffect
        val wv = webViewRef
        if (wv != null) {
            wv.loadUrl(target)
            vm.consumeLoadRequest()
        }
    }

    Column(modifier.fillMaxSize()) {
        // —— نوار ابزار فشرده ——
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("فرم نوبت IVSF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            val profileLine = state.activeProfile?.let { p ->
                val names = listOf(p.name, p.surname).filter { it.isNotBlank() }.joinToString(" ")
                "فعال: ${p.displayName}" + if (names.isNotBlank()) " ($names)" else ""
            } ?: "پروفایل فعال نیست — از تب پروفایل‌ها یکی را فعال کنید"

            Text(
                profileLine,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.activeProfile == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )

            OutlinedTextField(
                value = state.url,
                onValueChange = vm::setUrl,
                label = { Text("آدرس") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { vm.requestLoad() },
                    modifier = Modifier.weight(1f),
                ) { Text("بارگذاری") }
                OutlinedButton(
                    onClick = { vm.togglePreview() },
                    modifier = Modifier.weight(1f),
                    enabled = state.activeProfile != null,
                ) { Text(if (state.showPreview) "بستن پیش‌نمایش" else "پیش‌نمایش") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val plan = state.fillPlan ?: return@Button
                        val js = FormFillPlanner.buildFillJavaScript(plan)
                        webViewRef?.evaluateJavascript(js) { result -> vm.onFillResult(result) }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = state.fillPlan != null && (state.fillPlan?.okCount ?: 0) > 0,
                ) { Text("اعمال روی فرم") }
                OutlinedButton(
                    onClick = {
                        webViewRef?.reload()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("بازنشانی") }
            }

            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            state.pageError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            if (state.showPreview && state.fillPlan != null) {
                val plan = state.fillPlan!!
                Card(
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp),
                ) {
                    Column(Modifier.padding(8.dp)) {
                        Text(
                            "پیش‌نمایش · موفق ${plan.okCount} · مشکل ${plan.problemCount}",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(plan.rows) { row ->
                                Text(
                                    "${row.profileField} → ${row.htmlName.ifBlank { row.htmlId }} = ${row.displayValue} [${row.status.name}]",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when (row.status) {
                                        FillStatus.OK, FillStatus.FILE -> MaterialTheme.colorScheme.primary
                                        FillStatus.NEEDS_REVIEW -> MaterialTheme.colorScheme.tertiary
                                        else -> MaterialTheme.colorScheme.error
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (state.loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        // —— WebView تمام فضای باقی‌مانده ——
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
                            // User-Agent نزدیک مرورگر موبایل کروم
                            userAgentString =
                                "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 " +
                                    "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                vm.setLoading(true)
                                vm.onPageError(null)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                vm.setLoading(false)
                                if (!url.isNullOrBlank() && url != "about:blank") {
                                    vm.setUrl(url)
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    vm.onPageError(
                                        "خطا در بارگذاری: ${error?.description ?: "نامشخص"}. اتصال اینترنت را بررسی کنید.",
                                    )
                                }
                            }

                            @SuppressLint("WebViewClientOnReceivedSslError")
                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?,
                            ) {
                                // برخی گواهی‌های دولتی ممکن است در دستگاه مشکل داشته باشند؛
                                // فقط برای همین دامنهٔ رسمی ادامه می‌دهیم.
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
                            ): Boolean {
                                // همهٔ ناوبری داخل همین WebView بماند (تأیید، CAPTCHA بعد از submit)
                                return false
                            }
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
                        // اولین بارگذاری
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
                    TextButton(onClick = { vm.requestLoad(DEFAULT_FORM_URL) }) {
                        Text("تلاش مجدد")
                    }
                }
            }
        }

        Text(
            "CAPTCHA بعد از Submit در همین صفحه ظاهر می‌شود و با CapMonster حل می‌شود. تأیید هم روی همین سایت است.",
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
