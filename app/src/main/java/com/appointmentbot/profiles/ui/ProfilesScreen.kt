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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.appointmentbot.profiles.ProfileOptions
import com.appointmentbot.profiles.toDraft
import java.io.BufferedReader
import java.io.InputStreamReader

enum class ProfilesPane { LIST, IMPORT_JSON, EXPORT }

@Composable
fun ProfilesRoute(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: ProfilesViewModel = viewModel(factory = ProfilesViewModel.factory(context))
    val state by vm.uiState.collectAsState()
    var pane by remember { mutableStateOf(ProfilesPane.LIST) }
    var editing by remember { mutableStateOf<ProfileDraft?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    var attachForId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.ensureDefaultMapping() }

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
        } catch (_: Exception) { }
    }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val text = BufferedReader(InputStreamReader(stream)).readText()
                val name = uri.lastPathSegment ?: "import.csv"
                vm.loadImportCsv(text, name)
                pane = ProfilesPane.IMPORT_JSON
            }
        } catch (_: Exception) { }
    }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val pid = attachForId
        attachForId = null
        if (uri == null || pid == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: Exception) { }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        vm.attachTazkira(pid, uri.toString(), mime)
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
                csv = state.exportCsv,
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
                        onClick = { csvPicker.launch(arrayOf("text/csv", "text/*", "application/vnd.ms-excel")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("ورود CSV/Excel") }
                    OutlinedButton(
                        onClick = {
                            vm.exportAll()
                            pane = ProfilesPane.EXPORT
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("خروجی JSON+CSV") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.activateAll() },
                        modifier = Modifier.weight(1f),
                        enabled = state.profiles.isNotEmpty(),
                    ) { Text("فعال‌سازی همه (${state.profiles.size})") }
                }
                if (state.queueIds.isNotEmpty()) {
                    Text(
                        "صف فعال: ${state.queueIds.size} نفر — در تب مرورگر «پر کردن همه» را بزنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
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
                                active = p.id == state.activeId || p.id in state.queueIds,
                                onActivate = { vm.setActive(p.id) },
                                onEdit = { editing = p.toDraft() },
                                onDelete = { deleting = p },
                                onAttachDoc = {
                                    attachForId = p.id
                                    docPicker.launch(arrayOf("image/*", "application/pdf"))
                                },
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
    onAttachDoc: () -> Unit,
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
                val place = when (p.team) {
                    "team2" -> "زاهدان"
                    "team3" -> "مشهد"
                    else -> p.team
                }
                val summary = listOfNotNull(
                    listOf(p.name, p.surname).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null },
                    p.phoneNumber.takeIf { it.isNotBlank() }?.let { "تلفن: ${it.take(4)}****" },
                    place.takeIf { it.isNotBlank() }?.let { "ثبت‌نام: $it" },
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
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAttachDoc) { Text("پیوست تذکره") }
                TextButton(onClick = onDelete) { Text("حذف") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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

    @Composable
    fun dropdown(label: String, value: String, options: List<String>, onChange: (String) -> Unit) {
        var expanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = value,
                onValueChange = {},
                readOnly = true,
                label = { Text(label) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(),
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(opt) },
                        onClick = {
                            onChange(opt)
                            expanded = false
                        },
                    )
                }
            }
        }
    }

    @Composable
    fun section(title: String) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (initial.id == null) "پروفایل جدید" else "ویرایش پروفایل", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        field("نام نمایشی پروفایل", d.displayName) { d = d.copy(displayName = it) }
        field("دسته‌بندی", d.category) { d = d.copy(category = it) }
        section("۱. معلومات شخصی")
        field("نام (name)", d.name) { d = d.copy(name = it) }
        field("تخلص (surname)", d.surname) { d = d.copy(surname = it) }
        field("نام پدر", d.fathersName) { d = d.copy(fathersName = it) }
        field("نام پدرکلان", d.grandfathersName) { d = d.copy(grandfathersName = it) }
        field("نام مادر", d.mothersName) { d = d.copy(mothersName = it) }
        dropdown("جنسیت", d.gender, ProfileOptions.gender) { d = d.copy(gender = it) }
        dropdown("شغل", d.occupation, ProfileOptions.occupation) { d = d.copy(occupation = it) }
        field("دین", d.religion) { d = d.copy(religion = it) }
        field("قوم (thumbprint)", d.thumbprint) { d = d.copy(thumbprint = it) }
        field("زبان مادری", d.motherTongue) { d = d.copy(motherTongue = it) }
        section("۲. معلومات تولد")
        field("تاریخ تولد (YYYY-MM-DD)", d.dateOfBirth) { d = d.copy(dateOfBirth = it) }
        field("کشور تولد", d.country) { d = d.copy(country = it) }
        field("ولایت", d.province) { d = d.copy(province = it) }
        field("شهر", d.city) { d = d.copy(city = it) }
        section("۳. محل سکونت")
        field("مدت اقامت خارج", d.durationOfResidenceAbroad) { d = d.copy(durationOfResidenceAbroad = it) }
        field("آخرین بازگشت (YYYY-MM-DD)", d.lastReturnDateToAfghanistan) { d = d.copy(lastReturnDateToAfghanistan = it) }
        field("محل سکونت فعلی", d.currentResidenced) { d = d.copy(currentResidenced = it) }
        section("۴. معلومات خانوادگی")
        dropdown("وضعیت تأهل", d.maritalStatus, ProfileOptions.maritalStatus) { d = d.copy(maritalStatus = it) }
        field("تعداد اعضای خانواده", d.numberOfChildren) { d = d.copy(numberOfChildren = it) }
        field("نام اعضای خانواده", d.chNames, singleLine = false) { d = d.copy(chNames = it) }
        section("۵. معلومات ارتباطی")
        field("تلفن", d.phoneNumber, KeyboardType.Phone) { d = d.copy(phoneNumber = it) }
        field("ایمیل", d.emailAddress, KeyboardType.Email) { d = d.copy(emailAddress = it) }
        field("آدرس پستی", d.postAddress, singleLine = false) { d = d.copy(postAddress = it) }
        section("۶. محل ثبت‌نام")
        var teamExpanded by remember { mutableStateOf(false) }
        val teamLabel = ProfileOptions.teams.firstOrNull { it.first == d.team }?.second ?: d.team
        ExposedDropdownMenuBox(expanded = teamExpanded, onExpandedChange = { teamExpanded = it }) {
            OutlinedTextField(
                value = teamLabel, onValueChange = {}, readOnly = true,
                label = { Text("محل ثبت‌نام") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(teamExpanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(),
            )
            ExposedDropdownMenu(expanded = teamExpanded, onDismissRequest = { teamExpanded = false }) {
                ProfileOptions.teams.forEach { (value, label) ->
                    DropdownMenuItem(
                        text = { Text("$label ($value)") },
                        onClick = {
                            d = d.copy(
                                team = value,
                                team2Detail = if (value == "team2") d.team2Detail else "",
                                team3Detail = if (value == "team3") d.team3Detail else "",
                            )
                            teamExpanded = false
                        },
                    )
                }
            }
        }
        when (d.team) {
            "team2" -> field("نوع سند زاهدان (team2_detail)", d.team2Detail) { d = d.copy(team2Detail = it) }
            "team3" -> field("نوع سند مشهد (team3_detail)", d.team3Detail) { d = d.copy(team3Detail = it) }
        }
        field("شماره سند خارجی", d.foreignDocumentNumber) { d = d.copy(foreignDocumentNumber = it) }
        section("۷. فیلدهای سفارشی")
        d.customFields.forEach { (k, v) ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text("$k = $v", modifier = Modifier.weight(1f))
                TextButton(onClick = { d = d.copy(customFields = d.customFields - k) }) { Text("حذف") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(value = customKey, onValueChange = { customKey = it }, label = { Text("کلید") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(value = customVal, onValueChange = { customVal = it }, label = { Text("مقدار") }, modifier = Modifier.weight(1f), singleLine = true)
        }
        OutlinedButton(
            onClick = {
                if (customKey.isNotBlank()) {
                    d = d.copy(customFields = d.customFields + (customKey.trim() to customVal))
                    customKey = ""; customVal = ""
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("افزودن فیلد سفارشی") }
        Text("پس از ذخیره، از کارت پروفایل «پیوست تذکره» را بزنید.", style = MaterialTheme.typography.bodySmall)
        errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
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
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("پیش‌نمایش ورود", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        state.importMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (preview == null) {
            Text("فایلی بارگذاری نشده یا نامعتبر است.")
            OutlinedButton(onClick = onClose) { Text("بازگشت") }
            return
        }
        Text("نسخه: ${preview.version} · سایت: ${preview.siteId} · ردیف: ${preview.rows.size}")
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(preview.rows, key = { it.index }) { row ->
                Card(shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("#${row.index + 1} ${row.draft.displayName}", fontWeight = FontWeight.SemiBold)
                        Text(
                            "وضعیت: ${row.status.name}" + if (row.message.isNotBlank()) " — ${row.message}" else "",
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
    csv: String?,
    busy: Boolean,
    modifier: Modifier,
    onClose: () -> Unit,
) {
    Column(
        modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("خروجی پروفایل‌ها", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (busy) Text("در حال آماده‌سازی…") else {
            Text("JSON v2:", fontWeight = FontWeight.SemiBold)
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(json ?: "—", modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
            Text("CSV:", fontWeight = FontWeight.SemiBold)
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(csv ?: "—", modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("بازگشت") }
    }
}
