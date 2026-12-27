package com.appointmentbot

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appointmentbot.browser.BrowserRoute
import com.appointmentbot.browser.BrowserViewModel
import com.appointmentbot.capmonster.ui.CapMonsterSettingsRoute
import com.appointmentbot.profiles.ui.ProfilesRoute
import com.appointmentbot.schedule.ScheduleRoute
import com.appointmentbot.schedule.ScheduleViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppointmentBotApp() }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun AppointmentBotApp() {
    var selected by remember { mutableStateOf("خانه") }
    var showCapMonster by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    BackHandler(enabled = showCapMonster || showAbout) {
        when {
            showCapMonster -> showCapMonster = false
            showAbout -> showAbout = false
        }
    }
    val sections = listOf("خانه", "پروفایل‌ها", "مرورگر", "زمان‌بندی", "تنظیمات")
    val context = LocalContext.current
    val browserVm: BrowserViewModel = viewModel(factory = BrowserViewModel.factory(context))
    val scheduleVm: ScheduleViewModel = viewModel(factory = ScheduleViewModel.factory(context))

    // اتصال اجراکننده واقعی Submit به زمان‌بندی
    scheduleVm.executor = browserVm

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = lightColorScheme()) {
            when {
                showCapMonster -> CapMonsterSettingsRoute(onBack = { showCapMonster = false })
                showAbout -> AboutUsScreen(onBack = { showAbout = false })
                else -> Scaffold(
                    topBar = { TopAppBar(title = { Text("مدیریت نوبت", fontWeight = FontWeight.Bold) }) },
                    bottomBar = {
                        NavigationBar {
                            sections.forEach { item ->
                                NavigationBarItem(
                                    selected = selected == item,
                                    onClick = { selected = item },
                                    icon = { Text("•") },
                                    label = { Text(item) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    when (selected) {
                        "پروفایل‌ها" -> ProfilesRoute(Modifier.padding(padding))
                        "مرورگر" -> BrowserRoute(Modifier.padding(padding), vm = browserVm)
                        "زمان‌بندی" -> ScheduleRoute(Modifier.padding(padding), scheduleVm = scheduleVm)
                        "تنظیمات" -> SettingsPane(
                            modifier = Modifier.padding(padding),
                            onCapMonster = { showCapMonster = true },
                            onAbout = { showAbout = true },
                        )
                        else -> HomePane(selected, Modifier.padding(padding))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePane(selected: String, modifier: Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("خوش آمدید", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("مدیریت پروفایل، تکمیل فرم، زمان‌بندی Submit و CapMonster")
        }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(selected, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(sectionDescription(selected))
                }
            }
        }
        item {
            Text("وضعیت قابلیت‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            listOf(
                "پروفایل JSON/CSV و مدارک",
                "فرم مستقل هر متقاضی (snapshot)",
                "زمان‌بندی Submit با ثانیه",
                "Action واقعی + خروجی",
                "CapMonster برای CAPTCHA",
            ).forEach { feature ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Text("•  $feature", Modifier.padding(14.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsPane(modifier: Modifier, onCapMonster: () -> Unit, onAbout: () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("تنظیمات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Button(onClick = onCapMonster, modifier = Modifier.fillMaxWidth()) {
            Text("تنظیمات CapMonster (حل CAPTCHA)")
        }
        OutlinedButton(onClick = onAbout, modifier = Modifier.fillMaxWidth()) {
            Text("درباره ما")
        }
    }
}

@Composable
private fun AboutUsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val phone = "09370713350"
    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("درباره ما", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("سازنده", style = MaterialTheme.typography.labelLarge)
                Text("صادق هاشمی", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("شماره همراه", style = MaterialTheme.typography.labelLarge)
                Text(phone, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("phone", phone))
                            Toast.makeText(context, "شماره کپی شد", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("کپی شماره") }
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                            context.startActivity(intent)
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("تماس") }
                }
            }
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("بازگشت") }
    }
}

private fun sectionDescription(section: String): String = when (section) {
    "پروفایل‌ها" -> "ساخت، ویرایش، ورود JSON/CSV و مدیریت مدارک."
    "مرورگر" -> "فرم سایت، پر کردن، snapshot هر متقاضی، CapMonster."
    "زمان‌بندی" -> "Submit در ساعت/دقیقه/ثانیه دقیق + خروجی Action."
    "تنظیمات" -> "CapMonster و درباره ما."
    else -> "نمای کلی برنامه."
}
