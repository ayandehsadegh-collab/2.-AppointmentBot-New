package com.appointmentbot.profiles.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appointmentbot.profiles.DuplicatePolicy
import com.appointmentbot.profiles.ImportRowStatus
import com.appointmentbot.profiles.Profile
import com.appointmentbot.profiles.ProfileDraft
import com.appointmentbot.profiles.toDraft
import java.io.BufferedReader
import java.io.InputStreamReader

enum class ProfilesPane { LIST, EDITOR, IMPORT_JSON, EXPORT }

@Composable
fun ProfilesRoute(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: ProfilesViewModel = viewModel(factory = ProfilesViewModel.factory(context))
    val state by vm.uiState.collectAsState()
    var pane by remember { mutableStateOf(ProfilesPane.LIST) }
    var editing by remember { mutableStateOf<ProfileDraft?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }

    BackHandler(enabled = pane != ProfilesPane.LIST || editing != null) {
        if (editing != null) editing = null
        else {
            pane = ProfilesPane.LIST
            vm.clearImport()
            vm.clearExport()
        }
    }

    val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val text = BufferedReader(InputStreamReader(stream)).readText()
                val name = uri.lastPathSegment ?: "import.json"
                vm.loadImportJson(text, name)
                pane = ProfilesPane.IMPORT_JSON
            }
        } catch (e: Exception) {
            // message shown via state if parse fails
        }
    }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف پروفایل") },
            text = { Text("پروفایل «${p.displayName}» و همهٔ اطلاعات و مدارک آن برای همیشه حذف می‌شود.") },
            confirmButton = { TextButton(onClick = { vm.delete(p.id); deleting = null }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("انصراف") } },
        )
    }

    when {
        editing != null -> {
            ProfileEditor(
                initial = editing!!,
                modifier = modifier,
                onCancel = { editing = null },
                onSave = { d, onErrors ->
                    vm.save(d) { errors ->
                        if (errors.isEmpty()) editing = null else onErrors(errors)
                    }
                },
            )
        }
        pane == ProfilesPane.IMPORT_JSON -> {
            ImportJsonPane(
                state = state,
                modifier = modifier,
                onApply = { policy -> vm.applyImport(policy) },
                onClose = {
                    pane = ProfilesPane.LIST
                    vm.clearImport()
                },
            )
        }
        pane == ProfilesPane.EXPORT -> {
            ExportPane(
                json = state.exportJson,
                busy = state.busy,
                modifier = modifier,
                onClose = {
                    pane = ProfilesPane.LIST
                    vm.clearExport()
                },
            )
        }
        else -> {
            Column(
                modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { editing = ProfileDraft() }, modifier = Modifier.weight(1f)) {
                        Text("افزودن دستی")
                    }
                    OutlinedButton(
                        onClick = { jsonPicker.launch(arrayOf("application/json", "text/*")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("ورود JSON") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            vm.exportAll()
                            pane = ProfilesPane.EXPORT
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("خروجی JSON") }
                    OutlinedButton(
                        onClick = { /* Excel phase 2 */ },
                        modifier = Modifier.weight(1f),
                        enabled = false,
                    ) { Text("ورود Excel (به‌زودی)") }
                }
                state.importMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedTextField(
                    value = state.query,
                    onValueChange = vm::setQuery,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("جست‌وجوی نام") },
                )
                if (state.categories.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.categories) { c ->
                            FilterChip(
                                selected = state.category == c,
                                onClick = { vm.setCategory(c) },
                                label = { Text(c) },
                            )
                        }
                    }
                }
                if (state.profiles.isEmpty()) {
                    Text("پروفایلی یافت نشد. از دکمه‌های بالا پروفایل بسازید یا وارد کنید.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.profiles, key = { it.id }) { p ->
                            ProfileCard(
                                p = p,
                                active = p.id == state.activeId,
                                onActivate = { vm.setActive(p.id) },
                                onEdit = { editing = p.toDraft() },
                                onDelete = { deleting = p },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(
    p: Profile,
    active: Boolean,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                p.displayName + if (active) "  (فعال)" else "",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
            )
            if (p.category.isNotBlank()) {
                Text("دسته: ${p.category}", style = MaterialTheme.typography.bodySmall)
            }
            if (p.readable) {
                val summary = listOfNotNull(
                    listOf(p.firstName, p.lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null },
                    p.nationalId.takeIf { it.isNotBlank() }?.let { "ملی: ${it.take(4)}****" },
                    p.passportNumber.takeIf { it.isNotBlank() }?.let { "پاسپورت: ${it.take(3)}***" },
                ).joinToString(" · ")
                if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    "اطلاعات رمزنگاری‌شده قابل خواندن نیست.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onActivate, enabled = !active) { Text("فعال‌سازی") }
                OutlinedButton(onClick = onEdit) { Text("ویرایش") }
                TextButton(onClick = onDelete) { Text("حذف") }
            }
        }
    }
}

@Composable
private fun ProfileEditor(
    initial: ProfileDraft,
    modifier: Modifier,
    onCancel: () -> Unit,
    onSave: (ProfileDraft, (List<String>) -> Unit) -> Unit,
) {
    var d by remember { mutableStateOf(initial) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var customKey by remember { mutableStateOf("") }
    var customVal by remember { mutableStateOf("") }

    @Composable
    fun field(
        label: String,
        value: String,
        type: KeyboardType = KeyboardType.Text,
        singleLine: Boolean = true,
        onChange: (String) -> Unit,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = type),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            if (initial.id == null) "پروفایل جدید" else "ویرایش پروفایل",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        field("نام پروفایل *", d.displayName) { d = d.copy(displayName = it) }
        field("دسته‌بندی", d.category) { d = d.copy(category = it) }
        field("نام", d.firstName) { d = d.copy(firstName = it) }
        field("نام خانوادگی", d.lastName) { d = d.copy(lastName = it) }
        field("نام پدر", d.fatherName) { d = d.copy(fatherName = it) }
        field("تاریخ تولد (YYYY-MM-DD)", d.birthDate) { d = d.copy(birthDate = it) }
        field("شماره شناسنامه", d.idNumber) { d = d.copy(idNumber = it) }
        field("کد ملی / شناسه هویتی", d.nationalId) { d = d.copy(nationalId = it) }
        field("شماره پاسپورت", d.passportNumber) { d = d.copy(passportNumber = it) }
        field("تاریخ صدور پاسپورت", d.passportIssueDate) { d = d.copy(passportIssueDate = it) }
        field("تاریخ انقضای پاسپورت", d.passportExpiryDate) { d = d.copy(passportExpiryDate = it) }
        field("کشور محل تولد", d.birthCountry) { d = d.copy(birthCountry = it) }
        field("کشور صادرکننده مدرک", d.issuingCountry) { d = d.copy(issuingCountry = it) }
        field("جنسیت", d.gender) { d = d.copy(gender = it) }
        field("وضعیت تأهل", d.maritalStatus) { d = d.copy(maritalStatus = it) }
        field("تلفن", d.phone, KeyboardType.Phone) { d = d.copy(phone = it) }
        field("ایمیل", d.email, KeyboardType.Email) { d = d.copy(email = it) }
        field("کشور", d.country) { d = d.copy(country = it) }
        field("شهر", d.city) { d = d.copy(city = it) }
        field("آدرس", d.address, singleLine = false) { d = d.copy(address = it) }
        field("کد پستی", d.postalCode) { d = d.copy(postalCode = it) }
        field("یادداشت", d.notes, singleLine = false) { d = d.copy(notes = it) }

        Text("فیلدهای سفارشی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        d.customFields.forEach { (k, v) ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text("$k = $v", modifier = Modifier.weight(1f))
                TextButton(onClick = { d = d.copy(customFields = d.customFields - k) }) { Text("حذف") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = customKey,
                onValueChange = { customKey = it },
                label = { Text("کلید") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            OutlinedTextField(
                value = customVal,
                onValueChange = { customVal = it },
                label = { Text("مقدار") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
        }
        OutlinedButton(
            onClick = {
                if (customKey.isNotBlank()) {
                    d = d.copy(customFields = d.customFields + (customKey.trim() to customVal))
                    customKey = ""
                    customVal = ""
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("افزودن فیلد سفارشی") }

        errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        Text(
            "اطلاعات شخصی با Android Keystore رمزنگاری و فقط روی همین دستگاه ذخیره می‌شود.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSave(d) { errors = it } }) { Text("ذخیره") }
            OutlinedButton(onClick = onCancel) { Text("انصراف") }
        }
    }
}

@Composable
private fun ImportJsonPane(
    state: ProfilesUiState,
    modifier: Modifier,
    onApply: (DuplicatePolicy) -> Unit,
    onClose: () -> Unit,
) {
    val preview = state.importPreview
    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("پیش‌نمایش ورود JSON", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        state.importMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (preview == null) {
            Text("فایلی بارگذاری نشده یا نامعتبر است.")
            OutlinedButton(onClick = onClose) { Text("بازگشت") }
            return
        }
        Text("نسخه: ${preview.version} · تعداد ردیف: ${preview.rows.size}")
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(preview.rows, key = { it.index }) { row ->
                Card(shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "#${row.index + 1} ${row.draft.displayName}",
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "وضعیت: ${row.status.name}" +
                                if (row.message.isNotBlank()) " — ${row.message}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = when (row.status) {
                                ImportRowStatus.OK -> MaterialTheme.colorScheme.primary
                                ImportRowStatus.DUPLICATE -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.error
                            },
                        )
                    }
                }
            }
        }
        Text("در صورت تکراری بودن:")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onApply(DuplicatePolicy.SKIP) }, enabled = !state.busy) { Text("رد کردن") }
            OutlinedButton(onClick = { onApply(DuplicatePolicy.REPLACE) }, enabled = !state.busy) { Text("جایگزینی") }
            OutlinedButton(onClick = { onApply(DuplicatePolicy.MERGE) }, enabled = !state.busy) { Text("ادغام") }
        }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("انصراف") }
    }
}

@Composable
private fun ExportPane(
    json: String?,
    busy: Boolean,
    modifier: Modifier,
    onClose: () -> Unit,
) {
    Column(
        modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("خروجی JSON تمام پروفایل‌ها", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (busy) {
            Text("در حال آماده‌سازی…")
        } else if (json == null) {
            Text("خروجی آماده نیست.")
        } else {
            Text(
                "متن زیر را کپی کنید یا بعداً از طریق اشتراک‌گذاری ذخیره کنید. اطلاعات حساس در خروجی وجود دارد — مراقب باشید.",
                style = MaterialTheme.typography.bodySmall,
            )
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(json, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("بازگشت") }
    }
}
