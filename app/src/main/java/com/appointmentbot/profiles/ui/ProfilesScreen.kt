package com.appointmentbot.profiles.ui

import androidx.activity.compose.BackHandler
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
import com.appointmentbot.profiles.Profile
import com.appointmentbot.profiles.ProfileDraft

@Composable
fun ProfilesRoute(modifier: Modifier = Modifier) {
    val vm: ProfilesViewModel = viewModel(factory = ProfilesViewModel.factory(LocalContext.current))
    val state by vm.uiState.collectAsState()
    // Plain remember: personal data must not end up in saved instance state.
    var editing by remember { mutableStateOf<ProfileDraft?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }

    BackHandler(enabled = editing != null) { editing = null }

    editing?.let { draft ->
        ProfileEditor(
            initial = draft,
            modifier = modifier,
            onCancel = { editing = null },
            onSave = { d, onErrors -> vm.save(d) { errors -> if (errors.isEmpty()) editing = null else onErrors(errors) } },
        )
        return
    }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف پروفایل") },
            text = { Text("پروفایل «${p.displayName}» و همهٔ اطلاعات آن برای همیشه حذف می‌شود.") },
            confirmButton = { TextButton(onClick = { vm.delete(p.id); deleting = null }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("انصراف") } },
        )
    }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = { editing = ProfileDraft() }, modifier = Modifier.fillMaxWidth()) { Text("افزودن پروفایل") }
        OutlinedTextField(
            value = state.query, onValueChange = vm::setQuery, singleLine = true,
            modifier = Modifier.fillMaxWidth(), label = { Text("جست‌وجوی نام") },
        )
        if (state.categories.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.categories) { c ->
                    FilterChip(selected = state.category == c, onClick = { vm.setCategory(c) }, label = { Text(c) })
                }
            }
        }
        if (state.profiles.isEmpty()) {
            Text("پروفایلی یافت نشد.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.profiles, key = { it.id }) { p ->
                    ProfileCard(
                        p = p, active = p.id == state.activeId,
                        onActivate = { vm.setActive(p.id) },
                        onEdit = {
                            editing = ProfileDraft(
                                p.id, p.displayName, p.category, p.firstName, p.lastName,
                                p.nationalId, p.phone, p.email, p.birthDate, p.notes,
                            )
                        },
                        onDelete = { deleting = p },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(p: Profile, active: Boolean, onActivate: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(p.displayName + if (active) "  (فعال)" else "", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            if (p.category.isNotBlank()) Text("دسته: ${p.category}", style = MaterialTheme.typography.bodySmall)
            if (!p.readable) {
                Text("اطلاعات رمزنگاری‌شدهٔ این پروفایل قابل خواندن نیست.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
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

    @Composable
    fun field(label: String, value: String, type: KeyboardType = KeyboardType.Text, singleLine: Boolean = true, onChange: (String) -> Unit) {
        OutlinedTextField(
            value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = type), modifier = Modifier.fillMaxWidth(),
        )
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (initial.id == null) "پروفایل جدید" else "ویرایش پروفایل", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        field("نام پروفایل *", d.displayName) { d = d.copy(displayName = it) }
        field("دسته‌بندی", d.category) { d = d.copy(category = it) }
        field("نام", d.firstName) { d = d.copy(firstName = it) }
        field("نام خانوادگی", d.lastName) { d = d.copy(lastName = it) }
        field("کد ملی / شمارهٔ هویتی", d.nationalId) { d = d.copy(nationalId = it) }
        field("تلفن", d.phone, KeyboardType.Phone) { d = d.copy(phone = it) }
        field("ایمیل", d.email, KeyboardType.Email) { d = d.copy(email = it) }
        field("تاریخ تولد", d.birthDate) { d = d.copy(birthDate = it) }
        field("یادداشت", d.notes, singleLine = false) { d = d.copy(notes = it) }
        errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        Text("اطلاعات شخصی با Android Keystore رمزنگاری و فقط روی همین دستگاه ذخیره می‌شود.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSave(d) { errors = it } }) { Text("ذخیره") }
            OutlinedButton(onClick = onCancel) { Text("انصراف") }
        }
    }
}
