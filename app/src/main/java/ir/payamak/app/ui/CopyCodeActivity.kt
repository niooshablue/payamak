package ir.payamak.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import ir.payamak.app.sms.Notifier
import ir.payamak.app.sms.Otp

/**
 * اکتیویتی شفاف برای «کپی کد» از نوار نوتیفیکیشن.
 *
 * چرا اکتیویتی و نه BroadcastReceiver؟ از اندروید ۱۰ به بعد، دسترسی به کلیپ‌بورد
 * فقط برای پنجره‌های فوکوس‌شده مجاز است؛ برادکست‌ریسیور پنجره فوکوس‌شده ندارد و
 * setPrimaryClip آن بی‌صدا شکست می‌خورد. این اکتیویتی شفاف، فوکوس دارد، کد را
 * کپی می‌کند، پیام می‌دهد و بلافاصله بسته می‌شود.
 */
class CopyCodeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = intent?.getStringExtra("body").orEmpty()
        val code = intent?.getStringExtra("code").orEmpty().ifBlank { Otp.find(body).orEmpty() }
        if (code.isNotBlank()) {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("code", code))
            Toast.makeText(this, "کد $code کپی شد", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "کدی در پیامک پیدا نشد", Toast.LENGTH_SHORT).show()
        }
        intent?.getStringExtra("key").orEmpty().takeIf { it.isNotEmpty() }?.let { Notifier.cancel(this, it) }
        finish()
    }
}
