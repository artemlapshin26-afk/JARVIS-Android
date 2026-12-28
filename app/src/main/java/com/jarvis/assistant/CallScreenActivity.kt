package com.jarvis.assistant

import android.app.Activity
import android.os.Bundle
import android.telecom.Call
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class CallScreenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        val call = JarvisInCallService.currentCallForScreen()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 48, 32, 48)
            setBackgroundColor(android.graphics.Color.rgb(8, 13, 24))
        }
        val number = call?.details?.handle?.schemeSpecificPart ?: "Входящий звонок"
        layout.addView(TextView(this).apply {
            text = "J.A.R.V.I.S.\n\n$number"
            textSize = 26f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
        })
        layout.addView(Button(this).apply {
            text = "ОТВЕТИТЬ"
            setOnClickListener {
                JarvisInCallService.answerCurrentCall()
                finish()
            }
        })
        layout.addView(Button(this).apply {
            text = "ОТКЛОНИТЬ"
            setOnClickListener {
                JarvisInCallService.rejectCurrentCall()
                finish()
            }
        })
        layout.addView(Button(this).apply {
            text = "ЗАВЕРШИТЬ РАЗГОВОР"
            setOnClickListener {
                JarvisInCallService.disconnectCurrentCall()
                finish()
            }
        })
        setContentView(layout)
    }
}