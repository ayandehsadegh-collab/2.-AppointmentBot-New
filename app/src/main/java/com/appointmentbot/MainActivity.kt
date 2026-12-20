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
                                label = { Text(item) }
                            )
                        }
                    }
                }
            ) { padding ->
              if (selected == "پروفایل‌ها") {
                ProfilesRoute(Modifier.padding(padding))
              } else LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text("خوش آمدید", style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold)
                        Text("نسخه پایه برنامه برای مدیریت پروفایل‌ها و پیگیری نوبت‌ها")
                    }
                    item {
                        Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(selected, style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold)
                                Text(sectionDescription(selected))
                            }
                        }
                    }
                    if (selected == "تنظیمات") {
                        item {
                            Button(onClick = { showCapMonster = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("تنظیمات CapMonster")
                            }
                        }
                    }
                    item {
                        Text("امکانات در حال توسعه", style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold)
                        listOf(
                            "مدیریت چند پروفایل و مدارک هر متقاضی",
                            "ورود و خروجی اطلاعات JSON و Excel",
                            "انتخاب تصویر برای فیلدهای بارگذاری مدارک",
                            "مرورگر داخلی با تأیید دستی کاربر",
                            "یادآوری زمان‌ها و گزارش وضعیت"
                        ).forEach { feature ->
                            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                                Text("•  $feature", Modifier.padding(14.dp))
                            }
                        }
                    }
                }
            }
          }
        }
    }
}

private fun sectionDescription(section: String): String = when (section) {
    "پروفایل‌ها" -> "در این بخش پروفایل‌ها، اطلاعات و مدارک هر متقاضی مدیریت خواهند شد."
    "مرورگر" -> "نشانی وب‌سایت بعداً اضافه می‌شود. CAPTCHA و تأییدهای امنیتی دستی خواهند بود."
    "زمان‌بندی" -> "یادآوری‌ها و زمان‌های پیگیری در این بخش نمایش داده می‌شوند."
    "تنظیمات" -> "تنظیمات زبان، پشتیبان‌گیری و نشانی وب‌سایت در این قسمت قرار می‌گیرند."
    else -> "نمای کلی برنامه و دسترسی سریع به بخش‌های اصلی."
}
