package com.xdrip.automedia

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.*

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var previewTimeframe = Timeframe.TWO_HOURS

    private lateinit var statusText: TextView
    private lateinit var previewImage: ImageView
    private lateinit var modeButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Start background media service immediately so Android Auto sees it
        val svcIntent = Intent(this, XdripMediaService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svcIntent)
        } else {
            startService(svcIntent)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D1117"))
            setPadding(48, 64, 48, 48)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val header = TextView(this).apply {
            text = "xDrip+ Android Auto Media"
            textSize = 22f
            setTextColor(Color.parseColor("#F0F6FC"))
            setPadding(0, 0, 0, 16)
        }

        statusText = TextView(this).apply {
            text = "Checking xDrip+ Local Web Service..."
            textSize = 15f
            setTextColor(Color.parseColor("#8B949E"))
            setPadding(0, 0, 0, 32)
        }

        previewImage = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(750, 750)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        modeButton = Button(this).apply {
            text = "Preview Mode: 2h (Tap to Cycle)"
            setOnClickListener {
                previewTimeframe = previewTimeframe.next()
                text = "Preview Mode: ${previewTimeframe.label} (Tap to Cycle)"
                refreshPreview()
            }
        }

        val refreshButton = Button(this).apply {
            text = "Refresh Data Now"
            setOnClickListener { refreshPreview() }
        }

        root.addView(header)
        root.addView(statusText)
        root.addView(previewImage)
        root.addView(modeButton)
        root.addView(refreshButton)

        setContentView(root)
        refreshPreview()
    }

    private fun refreshPreview() {
        scope.launch {
            val state = XdripRepository.fetchDashboardState()
            statusText.text = if (state.connected) {
                "Connected to xDrip+ (127.0.0.1:17580)"
            } else {
                "Waiting for xDrip+ Web Service (Enable in Settings > Inter-app)"
            }
            statusText.setTextColor(
                Color.parseColor(if (state.connected) "#3FB950" else "#F85149")
            )
            val bmp = GlucoseGraphRenderer.render(state, previewTimeframe)
            previewImage.setImageBitmap(bmp)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
