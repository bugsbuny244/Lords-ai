package com.lordsmobileai

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("lords_ai", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val btnStart = findViewById<Button>(R.id.btnStart)
        val btnStop  = findViewById<Button>(R.id.btnStop)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)

        if (OverlayService.isRunning) {
            tvStatus.text = "AI Observer is running ⚔️"
            btnStart.visibility = View.GONE
            btnStop.visibility  = View.VISIBLE
        }

        btnStart.setOnClickListener {
            val apiKey = prefs.getString("api_key", "").orEmpty()
            if (apiKey.isEmpty()) {
                showApiKeyDialog { launch(tvStatus, btnStart, btnStop) }
            } else {
                launch(tvStatus, btnStart, btnStop)
            }
        }

        btnStop.setOnClickListener {
            stopService(Intent(this, OverlayService::class.java))
            tvStatus.text = "Stopped 🔴"
            btnStart.visibility = View.VISIBLE
            btnStop.visibility  = View.GONE
        }
    }

    private fun launch(tvStatus: TextView, btnStart: Button, btnStop: Button) {
        if (!Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("One permission needed")
                .setMessage("Lords AI needs to draw over other apps so the ⚔️ bubble can float over your game.")
                .setPositiveButton("Grant") { _, _ ->
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        startActivity(Intent(this, PermissionActivity::class.java))
        tvStatus.text = "AI Observer is running ⚔️"
        btnStart.visibility = View.GONE
        btnStop.visibility  = View.VISIBLE
    }

    private fun showApiKeyDialog(onSaved: () -> Unit) {
        val input = EditText(this).apply {
            hint = "sk-ant-api03-..."
            textSize = 13f
            setPadding(48, 32, 48, 32)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("⚔️ Enter your API Key")
            .setMessage("Paste your Anthropic API key.\nGet one free at console.anthropic.com\n\nSaved only on this phone — never shared.")
            .setView(input)
            .setPositiveButton("Save & Start") { _, _ ->
                val key = input.text.toString().trim()
                if (key.isEmpty()) {
                    Toast.makeText(this, "Key can't be empty", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.edit().putString("api_key", key).apply()
                    onSaved()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
