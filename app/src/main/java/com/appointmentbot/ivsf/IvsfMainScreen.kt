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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
            vm.loadJson(uri, name)
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            vm.setHtmlFolder(uri, uri.lastPathSegment)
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
            OutlinedButton(
                onClick = { jsonPicker.launch(arrayOf("application/json", "text/*", "*/*")) },
                modifier = Modifier.weight(1f),
            ) { Text("انتخاب JSON") }
            OutlinedButton(onClick = { folderPicker.launch(null) }, Modifier.weight(1f)) {
                Text("ذخیره HTML")
            }
            OutlinedButton(onClick = { vm.testSite() }, Modifier.weight(1f)) {
                Text("تست سایت")
            }
        }

        when {
            state.jsonValid -> Text("JSON: معتبر ✓ — ${state.jsonName}", color = Color(0xFF1565C0))
            state.jsonError.isNotBlank() -> Text("JSON: ${state.jsonError}", color = Color.Red)
        }
        Text("پوشه HTML: ${state.htmlFolderLabel}", fontSize = 12.sp)
        if (state.siteTest.isNotBlank()) Text(state.siteTest, fontSize = 12.sp)

        Text("ساعت اجرای روزانه (ساعت:دقیقه:ثانیه)", fontSize = 12.sp)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallIntField(state.scheduleH) { vm.setSchedule(it, state.scheduleM, state.scheduleS) }
            Text(":")
            SmallIntField(state.scheduleM) { vm.setSchedule(state.scheduleH, it, state.scheduleS) }
            Text(":")
            SmallIntField(state.scheduleS) { vm.setSchedule(state.scheduleH, state.scheduleM, it) }
            Spacer(Modifier.width(8.dp))
            Text("فاصله")
            SmallIntField(state.gapSeconds) { vm.setGap(it) }
        }

        Text("بازه ردیف‌ها: از / تا", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallIntField(state.rangeFrom) { vm.setRange(it, state.rangeTo) }
            Text("تا")
            SmallIntField(state.rangeTo) { vm.setRange(state.rangeFrom, it) }
            Text("${state.total} نفر")
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.armSchedule(true) }, enabled = !state.running, modifier = Modifier.weight(1f)) {
                Text("اجرای ساعت")
            }
            Button(onClick = { vm.runManual() }, enabled = !state.running, modifier = Modifier.weight(1f)) {
                Text("اجرای دستی")
            }
            OutlinedButton(onClick = { vm.stop() }, Modifier.weight(1f)) { Text("توقف") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { tazkiraPicker.launch(arrayOf("image/*")) }) {
                Text("عکس تذکره")
            }
            OutlinedButton(onClick = { showSettings = !showSettings }) {
                Text(if (showSettings) "بستن تنظیمات" else "تنظیمات")
            }
            OutlinedButton(onClick = { vm.clearAllStates() }) {
                Text("پاک وضعیت تکراری")
            }
        }

        if (showSettings) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("۱) فایل و اطلاعات", fontWeight = FontWeight.Bold)
                    Text("JSON: ${state.jsonName.ifBlank { "—" }}")
                    Text("پوشه HTML: ${state.htmlFolderLabel}")
                    Text("بازه: ${state.rangeFrom}–${state.rangeTo} از ${state.total}")
                    Text("۲) اجرا و ارتباط", fontWeight = FontWeight.Bold)
                    Text(
                        "ساعت: ${state.scheduleH.toString().padStart(2, '0')}:" +
                            "${state.scheduleM.toString().padStart(2, '0')}:" +
                            "${state.scheduleS.toString().padStart(2, '0')} | فاصله ${state.gapSeconds}ث",
                    )
                    Text("زمان‌بندی: ${if (state.scheduleArmed) "فعال" else "خاموش"}")
                    if (state.scheduleArmed) {
                        OutlinedButton(onClick = { vm.armSchedule(false) }) { Text("خاموش کردن زمان‌بندی") }
                    }
                }
            }
        }

        if (state.summary.isNotBlank()) Text(state.summary, fontWeight = FontWeight.Medium)

        Text("گزارش زنده هر ردیف (لمس برای جزئیات)", fontSize = 13.sp)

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
                            "ردیف ${row.index} | ${row.applicant.displayName}",
                            fontWeight = FontWeight.SemiBold,
                        )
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
private fun SmallIntField(value: Int, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it.filter { ch -> ch.isDigit() }.take(3)
            text.toIntOrNull()?.let(onChange)
        },
        modifier = Modifier.width(72.dp),
        singleLine = true,
    )
}
