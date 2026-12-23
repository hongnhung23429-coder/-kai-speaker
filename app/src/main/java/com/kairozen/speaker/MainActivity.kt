package com.kairozen.speaker

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/**
 * Kai Speaker — control YOUR OWN phone's audio output.
 * Android has no public API to disconnect a paired Bluetooth speaker, so "disconnect" opens the
 * system Bluetooth settings; everything else (volume, mute, pause, phone speaker, sleep timer) is done in-app.
 */
class MainActivity : Activity() {
    private lateinit var am: AudioManager
    private lateinit var devicesBox: LinearLayout
    private lateinit var status: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null
    private val sliders = mutableMapOf<Int, SeekBar>()

    private val cb = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) { renderDevices() }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) { renderDevices() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(Color.parseColor("#1A2466")) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }

    private fun title(t: String) = TextView(this).apply {
        text = t; setTextColor(Color.WHITE); textSize = 17f; setPadding(0, 0, 0, dp(8))
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun btn(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setTextColor(Color.WHITE); textSize = 15f
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#2F6BFF")) }
        layoutParams = LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(8) }
        setOnClickListener { onClick() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        window.statusBarColor = Color.parseColor("#0A1050")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(28))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0A1050")); addView(root)
        }
        setContentView(scroll)

        root.addView(TextView(this).apply {
            text = "🔊 Kai Speaker"; setTextColor(Color.WHITE); textSize = 26f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        status = TextView(this).apply { setTextColor(Color.parseColor("#9FB6E8")); textSize = 13f; setPadding(0, dp(4), 0, dp(14)) }
        root.addView(status)

        // 1) Connected output devices
        val c1 = card(); c1.addView(title("Audio outputs"))
        devicesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c1.addView(devicesBox)
        c1.addView(btn("⛓ Disconnect Bluetooth speaker (open Bluetooth settings)") {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        })
        root.addView(c1)

        // 2) Volumes
        val c2 = card(); c2.addView(title("Volume"))
        addVolume(c2, "Media", AudioManager.STREAM_MUSIC)
        addVolume(c2, "Ringtone", AudioManager.STREAM_RING)
        addVolume(c2, "Alarm", AudioManager.STREAM_ALARM)
        c2.addView(btn("🔇 Mute media") { setMusicVolume(0) })
        c2.addView(btn("🔉 Media 50%") { setMusicVolume(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 2) })
        root.addView(c2)

        // 3) Playback
        val c3 = card(); c3.addView(title("Playback"))
        c3.addView(btn("⏸ Pause all media") { mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE); toast("Pause sent") })
        c3.addView(btn("📱 Use phone speaker (calls)") { usePhoneSpeaker(true) })
        c3.addView(btn("↩ Back to automatic output") { usePhoneSpeaker(false) })
        root.addView(c3)

        // 4) Sleep timer
        val c4 = card(); c4.addView(title("Sleep timer (pause + mute)"))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (m in intArrayOf(15, 30, 60)) {
            row.addView(Button(this).apply {
                text = "$m min"; isAllCaps = false; setTextColor(Color.WHITE)
                background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#2F6BFF")) }
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
                setOnClickListener { startSleep(m) }
            })
        }
        c4.addView(row)
        c4.addView(btn("✕ Cancel timer") { cancelSleep(); toast("Timer cancelled") })
        root.addView(c4)
    }

    private fun addVolume(parent: LinearLayout, label: String, stream: Int) {
        parent.addView(TextView(this).apply { text = label; setTextColor(Color.parseColor("#9FB6E8")); textSize = 13f })
        val sb = SeekBar(this).apply {
            max = am.getStreamMaxVolume(stream); progress = am.getStreamVolume(stream)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    try { am.setStreamVolume(stream, p, 0) }
                    catch (e: SecurityException) { toast("Not allowed (Do Not Disturb?)") }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        sliders[stream] = sb
        parent.addView(sb)
    }

    private fun setMusicVolume(v: Int) {
        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) } catch (e: SecurityException) { toast("Not allowed"); return }
        sliders[AudioManager.STREAM_MUSIC]?.progress = v
    }

    private fun mediaKey(code: Int) {
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun usePhoneSpeaker(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 31) {
            if (on) {
                val spk = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (spk != null && am.setCommunicationDevice(spk)) toast("Phone speaker selected (call audio)")
                else toast("Phone speaker not available")
            } else { am.clearCommunicationDevice(); toast("Automatic output restored") }
        } else {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = on // Android < 12 has no setCommunicationDevice; removal: when minSdk >= 31
            toast(if (on) "Speakerphone on (call audio)" else "Speakerphone off")
        }
    }

    private fun startSleep(min: Int) {
        cancelSleep()
        val r = Runnable { mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE); setMusicVolume(0); toast("Sleep timer done") }
        sleepRunnable = r
        ui.postDelayed(r, min * 60_000L)
        toast("Will pause in $min min (keep this app open)")
    }

    private fun cancelSleep() { sleepRunnable?.let { ui.removeCallbacks(it) }; sleepRunnable = null }

    private fun typeName(t: Int): String = when (t) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (music)"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (call)"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headphones"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB audio"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        else -> "Other ($t)"
    }

    private fun renderDevices() {
        devicesBox.removeAllViews()
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        if (outs.isEmpty()) devicesBox.addView(TextView(this).apply { text = "No output device"; setTextColor(Color.WHITE) })
        for (d in outs) {
            val bt = d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            devicesBox.addView(TextView(this).apply {
                text = (if (bt) "🎧 " else "🔈 ") + (d.productName?.toString() ?: "?") + "\n    " + typeName(d.type)
                setTextColor(if (bt) Color.parseColor("#7DD3FC") else Color.WHITE); textSize = 14f
                setPadding(0, dp(4), 0, dp(4))
            })
        }
        status.text = "${outs.size} output device(s) • live"
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    override fun onStart() {
        super.onStart()
        am.registerAudioDeviceCallback(cb, ui)
        renderDevices()
        for ((s, sb) in sliders) sb.progress = am.getStreamVolume(s)
    }

    override fun onStop() { am.unregisterAudioDeviceCallback(cb); super.onStop() }
}
