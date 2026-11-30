package com.example.locationlink

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var state: TextView
    private val ui = Handler(Looper.getMainLooper())

    private val refresher = object : Runnable {
        override fun run() {
            refreshState()
            ui.postDelayed(this, 700)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        input = findViewById(R.id.linkInput)
        status = findViewById(R.id.status)
        state = findViewById(R.id.state)

        // Link shared from Google Maps via the Share sheet
        if (intent?.action == Intent.ACTION_SEND)
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { input.setText(it) }

        findViewById<Button>(R.id.pasteBtn).setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.let { input.setText(it) }
        }
        findViewById<Button>(R.id.startBtn).setOnClickListener { start() }
        findViewById<Button>(R.id.stopBtn).setOnClickListener {
            MockLocationService.error = null
            stopService(Intent(this, MockLocationService::class.java))
            status.text = "Stopped"
        }
        requestPermissions()
    }

    override fun onResume() {
        super.onResume()
        ui.post(refresher)
    }

    override fun onPause() {
        ui.removeCallbacks(refresher)
        super.onPause()
    }

    private fun refreshState() {
        val err = MockLocationService.error
        state.text = when {
            MockLocationService.running ->
                "● MOCK LOCATION ON\n" + "%.5f, %.5f".format(Locale.US, MockLocationService.curLat, MockLocationService.curLng)
            err != null -> "⚠ $err"
            else -> "○ OFF (real location)"
        }
    }

    private fun requestPermissions() {
        val needed = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1)
    }

    private fun start() {
        val text = input.text.toString()
        if (text.isBlank()) { status.text = "Paste a link first"; return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            status.text = "Allow location permission, then tap Set location again"
            requestPermissions()
            return
        }
        status.text = "Reading link…"
        Thread {
            val coords = LinkParser.parse(text)
            runOnUiThread {
                if (coords == null) {
                    status.text = "Couldn't find a location in that link.\n" +
                        "Ask your friend to share a pin / \"Send your current location\", or paste lat,lng.\n" +
                        "[" + LinkParser.lastDebug + "]"
                } else {
                    val i = Intent(this, MockLocationService::class.java)
                        .putExtra("lat", coords.first)
                        .putExtra("lng", coords.second)
                    ContextCompat.startForegroundService(this, i)
                    status.text = "Link read: %.5f, %.5f".format(Locale.US, coords.first, coords.second)
                }
            }
        }.start()
    }
}
