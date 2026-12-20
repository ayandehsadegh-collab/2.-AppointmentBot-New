package com.appointmentbot.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appointmentbot.profiles.DOC_TAZKIRA
import com.appointmentbot.profiles.SITE_ID_IVSF_GSIA

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserRoute(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: BrowserViewModel = viewModel(factory = BrowserViewModel.factory(context))
    val state by vm.uiState.collectAsState()

    LaunchedEffect(Unit) { vm.bootstrap() }

    var webView by remember { mutableStateOf<WebView?>(null) }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val cb = filePathCallback
        filePathCallback = null
        if (uri != null) cb?.onReceiveValue(arrayOf(uri)) else cb?.onReceiveValue(null)
    }

    Column(modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("مرورگر و تکمیل فرم", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // Active profile
        Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("پروفایل فعال", fontWeight = FontWeight.SemiBold)
                if (state.activeProfile == null) {
                    Text("هیچ پروفایلی فعال نیست. از بخش پروفایل‌ها یکی را فعال کنید.", color = MaterialTheme.colorScheme.error)
                } else {
                    Text(state.activeProfile!!.displayName)
                    Text(
                        listOf(state.activeProfile!!.name, state.activeProfile!!.surname)
                            .filter { it.isNotBlank() }.joinToString(" "),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        OutlinedTextField(
            value = state.url,
            onValueChange = vm::setUrl,
            label = { Text("آدرس سایت") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    webView?.loadUrl(state.url.trim())
                    vm.onNavigating()
                },
                modifier = Modifier.weight(1f),
                enabled = state.url.isNotBlank(),
            ) { Text("بارگذاری") }
            OutlinedButton(
                onClick = { vm.buildPreview() },
                modifier = Modifier.weight(1f),
                enabled = state.activeProfile != null,
            ) { Text("پیش‌نمایش پر کردن") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val plan = state.fillPlan ?: return@Button
                    val js = FormFillPlanner.buildFillJavaScript(plan)
                    webView?.evaluateJavascript(js) { result ->
                        vm.onFillResult(result)
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = state.fillPlan != null && (state.fillPlan?.okCount ?: 0) > 0,
            ) { Text("اعمال روی فرم") }
            OutlinedButton(
                onClick = { webView?.reload() },
                modifier = Modifier.weight(1f),
            ) { Text("بازنشانی صفحه") }
        }

        state.message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        // Preview panel
        state.fillPlan?.let { plan ->
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().height(180.dp)) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        "پیش‌نمایش: ${plan.profileLabel} · موفق ${plan.okCount} · مشکل ${plan.problemCount}",
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(plan.rows) { row ->
                            Text(
                                "${row.profileField} → ${row.htmlName.ifBlank { row.htmlId }} = ${row.displayValue} [${row.status.name}]",
                                style = MaterialTheme.typography.bodySmall,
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

        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = true
                        settings.allowContentAccess = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                vm.setLoading(true)
                            }
                            override fun onPageFinished(view: WebView?, url: String?) {
                                vm.setLoading(false)
                                if (url != null) vm.setUrl(url)
                            }
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallbackParam: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?,
                            ): Boolean {
                                filePathCallback?.onReceiveValue(null)
                                filePathCallback = filePathCallbackParam
                                // Prefer profile-bound document if available
                                val docUri = state.tazkiraUri
                                if (docUri != null) {
                                    try {
                                        filePathCallback?.onReceiveValue(arrayOf(Uri.parse(docUri)))
                                        filePathCallback = null
                                        return true
                                    } catch (_: Exception) { }
                                }
                                val types = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }?.toTypedArray()
                                    ?: arrayOf("image/*", "application/pdf")
                                fileChooser.launch(types)
                                return true
                            }
                        }
                        webView = this
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { /* keep instance */ },
            )
        }

        Text(
            "تکمیل فیلدها از پروفایل فعال و نگاشت $SITE_ID_IVSF_GSIA انجام می‌شود. CAPTCHA از طریق CapMonster حل می‌شود. ارسال نهایی روی دکمهٔ خود سایت است.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.apply {
                stopLoading()
                destroy()
            }
            webView = null
        }
    }
}
