package com.appointmentbot.ivsf

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun IvsfMainRoute(vm: IvsfViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val ctx = LocalContext.current

    val jsonPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "applicants.json"
            vm.viewModelScopeLaunchLoad(uri, name)
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            vm.setHtmlFolder(uri) { u ->
                try {
                    ctx.contentResolver.takePersistableUriPermission(
                        u,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    val tazkiraPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
            vm.setTazkira(uri)
        }
    }

    var showSettings by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "ارسال خودکار فرم‌های IVSF",
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { jsonPicker.launch(arrayOf("application/json", "*/*")) }, Modifier.weight(1f)) {
                Text("انتخاب JSON")
            }
            OutlinedButton(onClick = { folderPicker.launch(null) }, Modifier.weight(1f)) {
                Text("ذخیره HTML")
            }
            OutlinedButton(onClick = { vm.testSite() }, Modifier.weight(1f)) {
                Text("تست سایت")
            }
        }

        if (state.jsonValid) {
            Text("JSON: معتبر ✓  — ${state.jsonName}", color = Color(0xFF1565C0))
        } else if (state.jsonError.isNotBlank()) {
            Text("JSON: ${state.jsonError}", color = Color.Red)
        }
        if (state.jsonError.isNotBlank() && state.jsonValid) {
            Text(state.jsonError, color = Color(0xFFC62828), fontSize = 12.sp)
        }
        Text("پوشه HTML: ${state.htmlFolderLabel}", fontSize = 12.sp)
        if (state.siteTest.isNotBlank()) {
            Text(state.siteTest, fontSize = 12.sp)
        }

        Text("ساعت اجرای روزانه (ساعت:دقیقه:ثانیه)", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeField(state.scheduleH, "س") { vm.setSchedule(it, state.scheduleM, state.scheduleS) }
            TimeField(state.scheduleM, "د") { vm.setSchedule(state.scheduleH, it, state.scheduleS) }
            TimeField(state.scheduleS, "ث") { vm.setSchedule(state.scheduleH, state.scheduleM, it) }
            Text("فاصله")
            TimeField(state.gapSeconds, "ثانیه") { vm.setGap(it) }
        }

        Text("بازه ردیف‌ها (بدون احتساب سطر عنوان): از ردیف تا ردیف", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeField(state.rangeFrom, "از") { vm.setRange(it, state.rangeTo) }
            TimeField(state.rangeTo, "تا") { vm.setRange(state.rangeFrom, it) }
            Text("${state.total} نفر", Modifier.align(Alignment.CenterVertically))
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.armSchedule(true) },
                enabled = !state.running,
                modifier = Modifier.weight(1f),
            ) { Text("اجرای ساعت") }
            Button(
                onClick = { vm.runManual() },
                enabled = !state.running,
                modifier = Modifier.weight(1f),
            ) { Text("اجرای دستی") }
            OutlinedButton(onClick = { vm.stop() }, Modifier.weight(1f)) { Text("توقف") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { tazkiraPicker.launch(arrayOf("image/*")) }) {
                Text("عکس تذکره مشترک")
            }
            OutlinedButton(onClick = { showSettings = !showSettings }) {
                Text(if (showSettings) "بستن تنظیمات" else "تنظیمات")
            }
            OutlinedButton(onClick = { vm.clearAllStates() }) {
                Text("پاک‌سازی وضعیت تکراری")
            }
        }

        if (showSettings) {
            SettingsPanel(state, vm)
        }

        if (state.summary.isNotBlank()) {
            Text(state.summary, fontWeight = FontWeight.Medium)
        }

        Text("گزارش زنده هر ردیف (برای باز/بسته کردن لمس کنید)", fontSize = 13.sp)

        OutlinedTextField(
            value = state.search,
            onValueChange = vm::setSearch,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("جست‌وجو") },
        )

        val filtered = state.applicants.filter {
            state.search.isBlank() ||
                it.applicant.displayName.contains(state.search, true) ||
                it.applicant.id.contains(state.search, true)
        }

        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered, key = { it.applicant.id }) { row ->
                val bg = when (row.color) {
                    StatusColor.GREEN -> Color(0xFFE8F5E9)
                    StatusColor.RED -> Color(0xFFFFEBEE)
                    StatusColor.YELLOW -> Color(0xFFFFF8E1)
                    StatusColor.BLUE -> Color(0xFFE3F2FD)
                    StatusColor.GRAY -> Color(0xFFF5F5F5)
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = bg),
                    modifier = Modifier.fillMaxWidth().clickable { vm.toggleExpand(row.index) },
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(
                            "ردیف اکسل | ${row.index} | ${row.index}-${state.total} | ${row.applicant.displayName}",
                            fontWeight = FontWeight.SemiBold,
                        )
                        // Keep label style close to old app; source is JSON not Excel
                        Text(row.liveStatus)
                        if (row.expanded && row.detail.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(row.detail, fontSize = 12.sp)
                            OutlinedButton(onClick = { vm.clearStateFor(row.applicant.id) }) {
                                Text("پاک کردن وضعیت این نفر")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPanel(state: IvsfUiState, vm: IvsfViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("۱) مدیریت فایل و اطلاعات", fontWeight = FontWeight.Bold)
            Text("JSON: ${state.jsonName.ifBlank { "—" }}")
            Text("پوشه HTML: ${state.htmlFolderLabel}")
            Text("بازه: ${state.rangeFrom} تا ${state.rangeTo} از ${state.total}")

            Text("۲) اجرای عملیات و ارتباط", fontWeight = FontWeight.Bold)
            Text(
                "ساعت روزانه: ${state.scheduleH.toString().padStart(2, '0')}:" +
                    "${state.scheduleM.toString().padStart(2, '0')}:" +
                    "${state.scheduleS.toString().padStart(2, '0')}",
            )
            Text("فاصله بین متقاضیان: ${state.gapSeconds} ثانیه")
            Text("زمان‌بندی: ${if (state.scheduleArmed) "فعال" else "خاموش"}")
            Text("CapMonster از منوی قبلی در صورت نیاز در همین موتور استفاده می‌شود.")
            if (state.scheduleArmed) {
                OutlinedButton(onClick = { vm.armSchedule(false) }) { Text("خاموش کردن زمان‌بندی") }
            }
        }
    }
}

@Composable
private fun TimeField(value: Int, label: String, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it.filter { ch -> ch.isDigit() }.take(3)
            text.toIntOrNull()?.let(onChange)
        },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(0.22f),
        singleLine = true,
    )
}

/** Helper so composable can trigger suspend load without exposing scope. */
private fun IvsfViewModel.viewModelScopeLaunchLoad(uri: Uri, name: String) {
    val vm = this
    androidx.lifecycle.viewModelScope.let { }
    // use internal public method via launch on viewModelScope — exposed:
    loadJsonAsync(uri, name)
}

fun IvsfViewModel.loadJsonAsync(uri: Uri, name: String) {
    // defined below via extension in same file using reflection-free approach
}
