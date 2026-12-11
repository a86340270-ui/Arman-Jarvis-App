package com.arman.jarvis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = "ARMAN JARVIS कंट्रोल सेंटर"
            textSize = 22f
            setPadding(0, 0, 0, 32)
        }

        val keyInput = EditText(this).apply {
            hint = "यहाँ अपनी Gemini API Key पेस्ट करें"
            setText(prefs.getString("gemini_key", ""))
        }

        val btnSaveKey = Button(this).apply {
            text = "1. API Key सेव करें"
            setOnClickListener {
                prefs.edit().putString("gemini_key", keyInput.text.toString().trim()).apply()
                Toast.makeText(this@MainActivity, "API Key सेव हो गई!", Toast.LENGTH_SHORT).show()
            }
        }

        val btnOverlay = Button(this).apply {
            text = "2. Overlay अनुमति दें"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else {
                    Toast.makeText(this@MainActivity, "Overlay पहले से चालू है!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnAccess = Button(this).apply {
            text = "3. Accessibility चालू करें (स्क्रीन कंट्रोल)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val btnStart = Button(this).apply {
            text = "4. JARVIS फ्लोटिंग बटन चालू करें"
            setOnClickListener {
                if (ActivityCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
                    Toast.makeText(this@MainActivity, "पहले माइक की अनुमति Allow करें", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "पहले Overlay अनुमति दें", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                startForegroundService(Intent(this@MainActivity, OverlayService::class.java))
                Toast.makeText(this@MainActivity, "JARVIS चालू हो गया!", Toast.LENGTH_SHORT).show()
            }
        }

        layout.addView(title)
        layout.addView(keyInput)
        layout.addView(btnSaveKey)
        layout.addView(btnOverlay)
        layout.addView(btnAccess)
        layout.addView(btnStart)
        setContentView(layout)

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }
    }
}
