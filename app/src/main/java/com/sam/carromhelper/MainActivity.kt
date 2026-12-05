package com.sam.carromhelper

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 120, 48, 48)
        }

        val btnStart = Button(this).apply {
            text = "تشغيل المسطرة العائمة"
            setOnClickListener {
                if (checkOverlayPermission()) {
                    startService(Intent(this@MainActivity, OverlayService::class.java))
                    Toast.makeText(context, "تم تشغيل الطبقة العائمة", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnStop = Button(this).apply {
            text = "إيقاف المسطرة العائمة"
            setOnClickListener {
                stopService(Intent(this@MainActivity, OverlayService::class.java))
                Toast.makeText(context, "تم الإيقاف", Toast.LENGTH_SHORT).show()
            }
        }

        val btnSync = Button(this).apply {
            text = "تحديث الإعدادات من GitHub الآن"
            setOnClickListener {
                val intent = Intent(this@MainActivity, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_RELOAD_CONFIG
                }
                startService(intent)
                Toast.makeText(context, "جاري سحب آخر إعدادات...", Toast.LENGTH_SHORT).show()
            }
        }

        layout.addView(btnStart)
        layout.addView(btnStop)
        layout.addView(btnSync)
        setContentView(layout)
    }

    private fun checkOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            Toast.makeText(this, "فعّل صلاحية الظهور فوق التطبيقات أولاً", Toast.LENGTH_LONG).show()
            return false
        }
        return true
    }
}
