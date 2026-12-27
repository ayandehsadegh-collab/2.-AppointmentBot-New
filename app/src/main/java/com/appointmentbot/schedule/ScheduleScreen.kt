package com.appointmentbot.schedule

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

    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("زمان‌بندی Submit", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "ساعت سیستم برای همه متقاضیان صف. قبل از شروع، تب مرورگر را باز کنید و فرم را یک‌بار بارگذاری کنید.",
            style = MaterialTheme.typography.bodySmall,
        )

        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("زمان هدف", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberPickerField("ساعت", state.hour, 0, 23, enabled = state.status != ScheduleStatus.COUNTDOWN && state.status != ScheduleStatus.RUNNING) {
                        vm.setHour(it)
                    }
                    NumberPickerField("دقیقه", state.minute, 0, 59, enabled = state.status != ScheduleStatus.COUNTDOWN && state.status != ScheduleStatus.RUNNING) {
                        vm.setMinute(it)
                    }
                    NumberPickerField("ثانیه", state.second, 0, 59, enabled = state.status != ScheduleStatus.COUNTDOWN && state.status != ScheduleStatus.RUNNING) {
                        vm.setSecond(it)
                    }
                }
                Text(
                    "انتخاب‌شده: %02d:%02d:%02d".format(state.hour, state.minute, state.second),
                    fontWeight = FontWeight.Bold,
                )
                Text("وضعیت: ${state.status.name}", style = MaterialTheme.typography.bodyMedium)
                if (state.status == ScheduleStatus.COUNTDOWN || state.status == ScheduleStatus.ARMED) {
                    val sec = (state.remainingMs / 1000).coerceAtLeast(0)
                    val h = sec / 3600
                    val m = (sec % 3600) / 60
                    val s = sec % 60
                    Text(
                        "شمارش معکوس: %02d:%02d:%02d".format(h, m, s),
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
                        enabled = state.status == ScheduleStatus.COUNTDOWN || state.status == ScheduleStatus.ARMED || state.status == ScheduleStatus.RUNNING,
                    ) { Text("لغو") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.runActionNow() },
                        modifier = Modifier.weight(1f),
                        enabled = state.status != ScheduleStatus.RUNNING,
                    ) { Text("اجرای فوری Action") }
                    OutlinedButton(
                        onClick = { vm.resetToIdle() },
                        modifier = Modifier.weight(1f),
                    ) { Text("بازنشانی") }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("خروجی Action", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { vm.clearLogs() }) { Text("پاک کردن") }
        }

        if (state.logs.isEmpty()) {
            Text("هنوز خروجی ثبت نشده. پس از اجرا، نتیجه واقعی اینجا می‌آید.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.logs) { log ->
                    Card(shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${log.profileName} · ${log.action} · ${if (log.ok) "موفق" else "ناموفق"}",
                                fontWeight = FontWeight.SemiBold,
                                color = if (log.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                            Text(log.detail, style = MaterialTheme.typography.bodySmall)
                            Text("زمان: ${log.atMs}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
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
