package com.appointmentbot.capmonster.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appointmentbot.capmonster.model.CaptchaRequestRecord
import com.appointmentbot.capmonster.model.RequestStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CapMonsterSettingsRoute(onBack: () -> Unit) {
    val vm: CapMonsterViewModel = viewModel(factory = CapMonsterViewModel.factory(LocalContext.current))
    val state by vm.uiState.collectAsState()
    CapMonsterSettingsScreen(
        state = state,
        onBack = onBack,
        onSaveKey = vm::saveKey,
        onDeleteKey = vm::deleteKey,
        onCheck = vm::checkConnection,
        onEnabledChange = vm::setEnabled,
        onAddHost = vm::addHost,
        onRemoveHost = vm::removeHost,
        onClearHistory = vm::clearHistory,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CapMonsterSettingsScreen(
    state: CapMonsterUiState,
    onBack: () -> Unit,
    onSaveKey: (String) -> Unit,
    onDeleteKey: () -> Unit,
    onCheck: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onAddHost: (String) -> Unit,
    onRemoveHost: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    // Plain remember (not rememberSaveable): the secret must not end up in saved instance state.
    var keyInput by remember { mutableStateOf("") }
    var hostInput by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("تنظیمات CapMonster", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.notice?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }

            item {
                SectionCard("کلید API") {
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (state.hasKey) "کلید ذخیره شده است (برای تغییر، کلید جدید وارد کنید)" else "کلید API") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSaveKey(keyInput); keyInput = "" },
                            enabled = keyInput.isNotBlank(),
                        ) { Text("ذخیره") }
                        OutlinedButton(onClick = onDeleteKey, enabled = state.hasKey) { Text("حذف کلید") }
                    }
                    Text("کلید با Android Keystore رمزنگاری می‌شود و هرگز نمایش داده یا در لاگ ثبت نمی‌شود.", style = MaterialTheme.typography.bodySmall)
                }
            }

            item {
                SectionCard("وضعیت اتصال") {
                    Button(onClick = onCheck, enabled = state.hasKey && state.connection !is ConnectionUiState.Checking) {
                        Text("بررسی اتصال")
                    }
                    Text(
                        when (val c = state.connection) {
                            ConnectionUiState.Idle -> "بررسی نشده"
                            ConnectionUiState.Checking -> "در حال بررسی…"
                            is ConnectionUiState.Connected -> "متصل ✓"
                            is ConnectionUiState.Failed -> "خطا: ${c.message}"
                        },
                    )
                    (state.connection as? ConnectionUiState.Connected)?.let { Text("اعتبار حساب: ${it.balance}") }
                }
            }

            item {
                SectionCard("فعال‌سازی") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("اتصال CapMonster فعال باشد")
                        Switch(checked = state.enabled, onCheckedChange = onEnabledChange, enabled = state.hasKey)
                    }
                }
            }

            item {
                SectionCard("سایت‌های مجاز") {
                    Text(
                        "فقط سایتی را اضافه کنید که قوانین آن حل خودکار کپچا را مجاز می‌داند. " +
                            "برای سایت‌های خارج از این فهرست هیچ درخواستی به CapMonster ارسال نمی‌شود.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("دامنه (مثلاً example.com)") },
                        singleLine = true,
                    )
                    Button(onClick = { onAddHost(hostInput); hostInput = "" }, enabled = hostInput.isNotBlank()) {
                        Text("تأیید و افزودن")
                    }
                    state.authorizedHosts.forEach { host ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(host)
                            TextButton(onClick = { onRemoveHost(host) }) { Text("حذف") }
                        }
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("تاریخچهٔ درخواست‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onClearHistory, enabled = state.history.isNotEmpty()) { Text("پاک‌کردن") }
                }
            }
            if (state.history.isEmpty()) {
                item { Text("هنوز درخواستی ثبت نشده است.") }
            } else {
                items(state.history, key = { it.id }) { HistoryItem(it) }
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun HistoryItem(r: CaptchaRequestRecord) {
    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${r.status.label()} — ${r.websiteHost}", fontWeight = FontWeight.SemiBold)
            Text("پروفایل: ${r.profileId} | درخواست: ${r.appointmentRequestId}", style = MaterialTheme.typography.bodySmall)
            Text("زمان: ${formatTime(r.updatedAt)}" + (r.taskId?.let { " | شناسه: $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
            r.cost?.let { Text("هزینه: $it", style = MaterialTheme.typography.bodySmall) }
            r.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            HorizontalDivider()
            Text("مراحل: " + r.transitions.joinToString(" ← ") { it.status.label() }, style = MaterialTheme.typography.bodySmall)
        }
    }
}

fun RequestStatus.label(): String = when (this) {
    RequestStatus.READY -> "آماده"
    RequestStatus.SENDING -> "در حال ارسال"
    RequestStatus.WAITING -> "در انتظار پاسخ"
    RequestStatus.SUCCEEDED -> "موفق"
    RequestStatus.FAILED -> "ناموفق"
    RequestStatus.TIMEOUT -> "Timeout"
    RequestStatus.CANCELLED -> "لغوشده"
}

private fun formatTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))
