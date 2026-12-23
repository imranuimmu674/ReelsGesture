package com.immu.reelsgesture

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private val requestCodePermissions = 101

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            val layout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(48, 48, 48, 48)
            }

            val title = TextView(this).apply {
                text = "ReelsGesture"
                textSize = 26f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 24)
            }

            val info = TextView(this).apply {
                text = "Hand Signs:\n• 1 finger = Next Reel\n• 2 fingers = Previous Reel\n• Open palm = Pause / Play"
                textSize = 16f
                setPadding(0, 0, 0, 48)
            }

            val btnAccessibility = Button(this).apply {
                text = "1. Enable Accessibility Service"
                setOnClickListener {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }

            val btnStart = Button(this).apply {
                text = "2. Start Hand Gestures"
                setOnClickListener {
                    if (hasRequiredPermissions()) {
                        val intent = Intent(this@MainActivity, CameraGestureService::class.java)
                        ContextCompat.startForegroundService(this@MainActivity, intent)
                        Toast.makeText(this@MainActivity, "ReelsGesture Started!", Toast.LENGTH_SHORT).show()
                    } else {
                        requestRequiredPermissions()
                    }
                }
            }

            val btnStop = Button(this).apply {
                text = "Stop Hand Gestures"
                setOnClickListener {
                    stopService(Intent(this@MainActivity, CameraGestureService::class.java))
                    Toast.makeText(this@MainActivity, "ReelsGesture Stopped", Toast.LENGTH_SHORT).show()
                }
            }

            layout.addView(title)
            layout.addView(info)
            layout.addView(btnAccessibility)
            layout.addView(btnStart)
            layout.addView(btnStop)

            setContentView(layout)
        } catch (e: Exception) {
            val errorText = TextView(this).apply {
                text = "Error: ${e.message}"
                setPadding(48, 120, 48, 48)
            }
            setContentView(errorText)
        }
    }

    private fun hasRequiredPermissions(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestRequiredPermissions() {
        val perms = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), requestCodePermissions)
    }
}
