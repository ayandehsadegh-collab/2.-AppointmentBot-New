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
import com.appointmentbot.automation.OpsRoute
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
    var showAbout by remember { mutableStateOf(false) }
    var opsMode by remember { mutableStateOf<String?>(null) } // fill | schedule

    BackHandler(enabled = showCapMonster || showAbout || opsMode != null) {
        when {
            showCapMonster -> showCapMonster = false
            showAbout -> showAbout = false
            opsMode != null -> opsMode = null
        }
    }

    // بدون تب مرورگر قابل مشاهده
    val sections = listOf("خانه", "پروفایل‌ها", "تنظیمات")

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = lightColorScheme()) {
            when {
                showCapMonster -> CapMonsterSettingsRoute(onBack = { showCapMonster = false })
                showAbout -> AboutUsScreen(onBack = { showAbout = false })
                opsMode != null -> Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(if (opsMode == "fill") "پر کردن فرم" else "زمان‌بندی و ارسال") },
                            navigationIcon = {
                                OutlinedButton(onClick = { opsMode = null }) { Text("بازگشت") }
                            },
                        )
                    },
                ) { padding ->
                    OpsRoute(
                        modifier = Modifier.padding(padding),
                        modeFillOnly = opsMode == "fill",
                    )
                }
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
                        "تنظیمات" -> SettingsPane(
                            modifier = Modifier.padding(padding),
                            onCapMonster = { showCapMonster = true },
                            onAbout = { showAbout = true },
                        )
                        else -> HomePane(
                            modifier = Modifier.padding(padding),
                            onFill = { opsMode = "fill" },
                            onSchedule = { opsMode = "schedule" },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePane(
    modifier: Modifier,
    onFill: () -> Unit,
    onSchedule: () -> Unit,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("خانه", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("عملیات سایت در پس‌زمینه انجام می‌شود؛ مرورگر قابل مشاهده حذف شده است.")
        }
        item {
            Button(onClick = onFill, modifier = Modifier.fillMaxWidth()) {
                Text("۱. پر کردن فرم")
            }
            Text(
                "بارگذاری متقاضیان، تکمیل فیلدها، اعتبارسنجی — بدون ارسال نهایی نوبت.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            Button(onClick = onSchedule, modifier = Modifier.fillMaxWidth()) {
                Text("۲. زمان‌بندی و ارسال فرم")
            }
            Text(
                "ساعت هدف، تذکره مشترک، پوشه خروجی، وضعیت زنده، CapMonster، ذخیره HTML پاسخ.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("نکات", fontWeight = FontWeight.SemiBold)
                    Text("• پروفایل‌ها را از تب پروفایل‌ها بسازید یا Import کنید.")
                    Text("• تاریخ تولد باید yy/mm/dd باشد (مثال 85/04/12).")
                    Text("• موفقیت فقط از پاسخ واقعی سایت تشخیص داده می‌شود.")
                    Text("• اگر سایت به JS سنگین وابسته باشد، نتیجه ممکن است «نامشخص» شود.")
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
            Text("CapMonster (API Key و CAPTCHA)")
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
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("تماس") }
                }
            }
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("بازگشت") }
    }
}
