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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appointmentbot.capmonster.ui.CapMonsterSettingsRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IvsfMainRoute(vm: IvsfViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val ctx = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var showCapMonster by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }

    if (showCapMonster) {
        CapMonsterSettingsRoute(onBack = { showCapMonster = false })
        return
    }

    val jsonPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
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
        if (uri != null) vm.setHtmlFolder(uri, uri.lastPathSegment)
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("ارسال خودکار فرم‌های IVSF", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "منو")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("تنظیمات") },
                            onClick = {
                                menuOpen = false
                                showCapMonster = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("درباره ما") },
                            onClick = {
                                menuOpen = false
                                showAbout = true
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                state.jsonValid ->
                    Text("JSON: معتبر ✓ — ${state.total} نفر — ${state.jsonName}", color = Color(0xFF1565C0))
                state.jsonError.isNotBlank() ->
                    Text("JSON: ${state.jsonError}", color = Color.Red)
            }
            Text("پوشه HTML: ${state.htmlFolderLabel}", fontSize = 12.sp)
            if (state.siteTest.isNotBlank()) {
                Text(state.siteTest, fontSize = 12.sp, color = if (state.siteTest.contains("موفق") || state.siteTest.contains("HTTP 2")) Color(0xFF2E7D32) else Color(0xFFC62828))
            }

            Text("ساعت اجرای روزانه (ساعت:دقیقه:ثانیه)", fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallIntField(state.scheduleH) { vm.setSchedule(it, state.scheduleM, state.scheduleS) }
                Text(":")
                SmallIntField(state.scheduleM) { vm.setSchedule(state.scheduleH, it, state.scheduleS) }
                Text(":")
                SmallIntField(state.scheduleS) { vm.setSchedule(state.scheduleH, state.scheduleM, it) }
            }

            Text("بازه ردیف‌ها (ارسال هم‌زمان در بازه)", fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                OutlinedButton(onClick = { vm.clearAllStates() }) {
                    Text("پاک وضعیت تکراری")
                }
            }

            if (state.summary.isNotBlank()) Text(state.summary, fontWeight = FontWeight.Medium)

            Text("گزارش زنده (لمس برای جزئیات — اسکرول به پایین)", fontSize = 13.sp)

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

            // weight(1f) so the list scrolls inside the column
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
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
                            Text("ردیف ${row.index} | ${row.applicant.displayName}", fontWeight = FontWeight.SemiBold)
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

    if (showAbout) {
        Dialog(onDismissRequest = { showAbout = false }) {
            Card(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("درباره ما", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("سازنده: صادق هاشمی")
                    Text("شماره همراه: 09370713350")
                    Text("برنامه ارسال خودکار فرم‌های IVSF", fontSize = 13.sp)
                    OutlinedButton(onClick = { showAbout = false }, Modifier.align(Alignment.End)) {
                        Text("بستن")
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
