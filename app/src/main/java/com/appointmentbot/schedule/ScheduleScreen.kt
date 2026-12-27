package com.appointmentbot.schedule

import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun ScheduleRoute(
    modifier: Modifier = Modifier,
    scheduleVm: ScheduleViewModel? = null,
) {
    val context = LocalContext.current
    val vm = scheduleVm ?: viewModel(factory = ScheduleViewModel.factory(context))
    val state by vm.state.collectAsState()

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: SecurityException) {}
            val name = runCatching {
                DocumentsContract.getTreeDocumentId(uri)?.substringAfterLast(':')
            }.getOrNull()
            vm.onFolderPicked(uri, name)
        }
    }

    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("زمان‌بندی Submit", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // 1. Time
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("۱. زمان اجرای Action", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val enabled = state.status != ScheduleStatus.COUNTDOWN && state.status != ScheduleStatus.RUNNING
                    NumberPickerField("ساعت", state.hour, 0, 23, enabled) { vm.setHour(it) }
                    NumberPickerField("دقیقه", state.minute, 0, 59, enabled) { vm.setMinute(it) }
                    NumberPickerField("ثانیه", state.second, 0, 59, enabled) { vm.setSecond(it) }
                }
                Text(
                    "انتخاب‌شده: %02d:%02d:%02d".format(state.hour, state.minute, state.second),
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // 2–3. Folder
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("۲. پوشه ذخیره‌سازی HTML و لاگ", fontWeight = FontWeight.SemiBold)
                if (state.folderOk && !state.folderDisplayName.isNullOrBlank()) {
                    Text("پوشه: ${state.folderDisplayName}", color = MaterialTheme.colorScheme.primary)
                    Text("داخل آن پوشه «لاگ» برای TXT ساخته می‌شود.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        "پوشه‌ای انتخاب نشده یا دسترسی از بین رفته. بدون پوشه، HTML/لاگ ذخیره نمی‌شود.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { folderPicker.launch(null) },
                        modifier = Modifier.weight(1f),
                    ) { Text("انتخاب پوشه ذخیره‌سازی") }
                    if (state.folderOk) {
                        OutlinedButton(onClick = { vm.clearFolder() }) { Text("حذف") }
                    }
                }
            }
        }

        // 4. Actions
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("۳. اجرا", fontWeight = FontWeight.SemiBold)
                Text("وضعیت: ${state.status.name}", style = MaterialTheme.typography.bodyMedium)
                if (state.status == ScheduleStatus.COUNTDOWN || state.status == ScheduleStatus.ARMED) {
                    val sec = (state.remainingMs / 1000).coerceAtLeast(0)
                    Text(
                        "شمارش معکوس: %02d:%02d:%02d".format(sec / 3600, (sec % 3600) / 60, sec % 60),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                state.message?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.arm() },
                        modifier = Modifier.weight(1f),
                        enabled = state.status != ScheduleStatus.COUNTDOWN && state.status != ScheduleStatus.RUNNING,
                    ) { Text("شروع زمان‌بندی") }
                    OutlinedButton(
                        onClick = { vm.cancel() },
                        modifier = Modifier.weight(1f),
                        enabled = state.status == ScheduleStatus.COUNTDOWN ||
                            state.status == ScheduleStatus.ARMED ||
                            state.status == ScheduleStatus.RUNNING,
                    ) { Text("لغو") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.runActionNow() },
                        modifier = Modifier.weight(1f),
                        enabled = state.status != ScheduleStatus.RUNNING,
                    ) { Text("اجرای فوری Action") }
                    OutlinedButton(onClick = { vm.resetToIdle() }, modifier = Modifier.weight(1f)) {
                        Text("بازنشانی")
                    }
                }
            }
        }

        // 5–6 Live report
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("گزارش زنده عملیات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { vm.clearLiveEvents() }) { Text("پاک کردن نمایش") }
        }
        Text(
            "پاک کردن فقط لیست روی صفحه است؛ فایل‌های داخل پوشه لاگ حذف نمی‌شوند.",
            style = MaterialTheme.typography.labelSmall,
        )

        if (state.liveEvents.isEmpty()) {
            Text("هنوز رویدادی ثبت نشده.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).heightIn(min = 120.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(state.liveEvents, key = { "${it.atMs}-${it.stage}-${it.profileId}-${it.detail.hashCode()}" }) { ev ->
                    Card(shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "[${ev.clock()}] ${ev.profileName} · ${ev.stage}",
                                fontWeight = FontWeight.SemiBold,
                                color = if (ev.isError) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            if (ev.detail.isNotBlank()) {
                                Text(ev.detail, style = MaterialTheme.typography.bodySmall)
                            }
                            if (ev.profileId != "-") {
                                Text("id: ${ev.profileId.take(12)}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // Summary logs (previous feature)
        if (state.logs.isNotEmpty()) {
            Text("خلاصه Action", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            state.logs.take(5).forEach { log ->
                Text(
                    "${log.profileName}: ${log.action} · ${if (log.ok) "موفق" else "ناموفق"} · ${log.outcome}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun NumberPickerField(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = { onChange((value - 1).coerceAtLeast(min)) }, enabled = enabled) { Text("-") }
            Text("%02d".format(value), modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp), fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { onChange((value + 1).coerceAtMost(max)) }, enabled = enabled) { Text("+") }
        }
    }
}
