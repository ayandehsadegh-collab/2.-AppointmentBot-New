package com.appointmentbot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import com.appointmentbot.browser.BrowserRoute
import com.appointmentbot.capmonster.ui.CapMonsterSettingsRoute
import com.appointmentbot.profiles.ui.ProfilesRoute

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
    BackHandler(enabled = showCapMonster) { showCapMonster = false }
    val sections = listOf("خانه", "پروفایل‌ها", "مرورگر", "زمان‌بندی", "تنظیمات")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = lightColorScheme()) {
            if (showCapMonster) {
                CapMonsterSettingsRoute(onBack = { showCapMonster = false })
            } else {
                Scaffold(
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
                        "مرورگر" -> BrowserRoute(Modifier.padding(padding))
                        else -> HomePane(
                            selected = selected,
                            modifier = Modifier.padding(padding),
                            onCapMonster = { showCapMonster = true },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePane(selected: String, modifier: Modifier, onCapMonster: () -> Unit) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("خوش آمدید", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("مدیریت پروفایل‌ها، مدارک و تکمیل فرم سایت")
        }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(selected, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(sectionDescription(selected))
                }
            }
        }
        if (selected == "تنظیمات") {
            item {
                Button(onClick = onCapMonster, modifier = Modifier.fillMaxWidth()) {
                    Text("تنظیمات CapMonster (حل CAPTCHA)")
                }
            }
        }
        if (selected == "زمان‌بندی") {
            item {
                Text("یادآوری‌های زمان‌بندی به‌زودی در این بخش فعال می‌شود. فعلاً از پروفایل فعال و مرورگر استفاده کنید.")
            }
        }
        item {
            Text("وضعیت قابلیت‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            listOf(
                "پروفایل کامل هم‌تراز فرم سایت + JSON v2",
                "ورود/خروج CSV سازگار با Excel",
                "مدارک متصل به profileId (تذکره)",
                "مرورگر داخلی + پیش‌نمایش و اعمال فیلدها",
                "CapMonster برای حل CAPTCHA",
            ).forEach { feature ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Text("•  $feature", Modifier.padding(14.dp))
                }
            }
        }
    }
}

private fun sectionDescription(section: String): String = when (section) {
    "پروفایل‌ها" -> "ساخت، ویرایش، ورود JSON/CSV و مدیریت مدارک هر متقاضی."
    "مرورگر" -> "بارگذاری سایت، پیش‌نمایش مقادیر پروفایل فعال، اعمال روی فیلدهای فرم با نگاشت ذخیره‌شده."
    "زمان‌بندی" -> "یادآوری‌ها و گزارش وضعیت (در حال تکمیل)."
    "تنظیمات" -> "CapMonster و تنظیمات برنامه."
    else -> "نمای کلی برنامه."
}
