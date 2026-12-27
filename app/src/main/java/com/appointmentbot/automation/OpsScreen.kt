package com.appointmentbot.automation

import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appointmentbot.schedule.ScheduleStatus
import java.util.Calendar

@Composable
fun OpsRoute(
    modifier: Modifier = Modifier,
    modeFillOnly: Boolean = false,
) {
    val context = LocalContext.current
    val vm: OpsViewModel = viewModel(factory = OpsViewModel.factory(context))
    val state by vm.state.collectAsState()

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: SecurityException) {}
            val name = runCatching { DocumentsContract.getTreeDocumentId(uri)?.substringAfterLast(':') }.getOrNull()
            vm.onFolderPicked(uri, name)
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: SecurityException) {}
            vm.setSharedTazkira(uri, uri.lastPathSegment)
        }
    }

    Column(modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (modeFillOnly) "پر کردن فرم (بدون ارسال)" else "زمان‌بندی و ارسال پس‌زمینه",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "بدون مرورگر قابل مشاهده — درخواست‌ها در پس‌زمینه با نشست HTTP ارسال می‌شوند.",
            style = MaterialTheme.typography.bodySmall,
        )

        // Folder + tazkira
        Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("پوشه خروجی: ${if (state.folderOk) state.folderName else "انتخاب نشده"}")
                Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text("انتخاب پوشه ذخیره‌سازی")
                }
                Text("تذکره مشترک: ${state.sharedTazkiraName ?: "انتخاب نشده"}")
                Button(
                    onClick = { imagePicker.launch(arrayOf("image/*", "application/pdf")) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("انتخاب تصویر مشترک تذکره") }
                Text(
                    "CapMonster: ${if (state.capMonsterReady) "آماده" else "خاموش یا بدون کلید"}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (!modeFillOnly) {
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ساعت هدف", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stepper("س", state.hour, 0, 23) { vm.setHour(it) }
                        Stepper("د", state.minute, 0, 59) { vm.setMinute(it) }
                        Stepper("ث", state.second, 0, 59) { vm.setSecond(it) }
                    }
                    Text("وضعیت زمان‌بندی: ${state.scheduleStatus.name}")
                    if (state.scheduleStatus == ScheduleStatus.COUNTDOWN) {
                        val sec = (state.remainingMs / 1000).coerceAtLeast(0)
                        Text(
                            "مانده: %02d:%02d:%02d".format(sec / 3600, (sec % 3600) / 60, sec % 60),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Selection
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.selectAll() }) { Text("همه") }
            OutlinedButton(onClick = { vm.clearSelection() }) { Text("هیچ") }
            OutlinedButton(onClick = { vm.refresh() }) { Text("بروزرسانی") }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(state.profiles, key = { it.id }) { p ->
                val selected = p.id in state.selectedIds
                val rt = state.runtimes.find { it.profileId == p.id }
                Card(
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (rt != null) vm.toggleExpand(p.id) else vm.toggleSelect(p.id)
                    },
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = selected, onCheckedChange = { vm.toggleSelect(p.id) })
                            Column(Modifier.weight(1f)) {
                                Text(p.displayName.ifBlank { "${p.name} ${p.surname}" }, fontWeight = FontWeight.SemiBold)
                                if (rt != null) {
                                    Text("${rt.status.labelFa}", color = MaterialTheme.colorScheme.primary)
                                    Text(
                                        "آخرین تغییر: ${formatClock(rt.updatedAtMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    rt.ticketNumber?.let { Text("تیکت: $it", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                        if (rt?.expanded == true) {
                            rt.events.takeLast(12).forEach { e ->
                                Text(
                                    "[${formatClock(e.atMs)}] ${e.status.labelFa} ${e.detail}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }

        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        val counts = state.runtimes.groupingBy { it.status }.eachCount()
        if (state.runtimes.isNotEmpty()) {
            Text(
                "موفق: ${counts.filterKeys { it == ApplicantStatus.TICKET_RECEIVED || it == ApplicantStatus.BOOKED }.values.sum()} · " +
                    "نامشخص: ${counts[ApplicantStatus.UNKNOWN_RESULT] ?: 0} · " +
                    "خطا: ${counts.filterKeys { it.name.startsWith("ERROR") }.values.sum()}",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (modeFillOnly) {
            Button(
                onClick = { vm.fillFormsOnly() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.running && state.selectedIds.isNotEmpty(),
            ) { Text("تکمیل فرم انتخاب‌شده‌ها") }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { vm.armSchedule() },
                    modifier = Modifier.weight(1f),
                    enabled = !state.running && state.scheduleStatus != ScheduleStatus.COUNTDOWN,
                ) { Text("زمان‌بندی") }
                Button(
                    onClick = { vm.startRunNow() },
                    modifier = Modifier.weight(1f),
                    enabled = !state.running && state.selectedIds.isNotEmpty(),
                ) { Text("ارسال فوری") }
            }
            OutlinedButton(
                onClick = { vm.stopRun(); vm.cancelSchedule() },
                modifier = Modifier.fillMaxWidth(),
                enabled = state.running || state.scheduleStatus == ScheduleStatus.COUNTDOWN,
            ) { Text("توقف") }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Row {
            OutlinedButton(onClick = { onChange((value - 1).coerceAtLeast(min)) }) { Text("-") }
            Text("%02d".format(value), modifier = Modifier.padding(8.dp), fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { onChange((value + 1).coerceAtMost(max)) }) { Text("+") }
        }
    }
}

private fun formatClock(ms: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return "%02d:%02d:%02d".format(
        c.get(Calendar.HOUR_OF_DAY),
        c.get(Calendar.MINUTE),
        c.get(Calendar.SECOND),
    )
}
