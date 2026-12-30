package com.hotspotcast.tv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvHotspotUrl: TextView
    private lateinit var btnStartMirror: Button
    private lateinit var switchZoomMode: Switch
    private lateinit var switchMuteTvAudio: Switch

    private lateinit var projectionManager: MediaProjectionManager
    private var mediaProjection: MediaProjection? = null
    private var isMirroring = false

    private val serverPort = 8080
    private val serverExecutor = Executors.newSingleThreadExecutor()
    private var serverSocket: ServerSocket? = null

    companion object {
        private const val REQUEST_MEDIA_PROJECTION = 1001
        private const val REQUEST_PERMISSIONS = 1002
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(64, 96, 64, 64)
            setBackgroundColor(android.graphics.Color.parseColor("#0A0A0C"))
        }

        val title = TextView(this).apply {
            text = "SpotCast TV"
            textSize = 28f
            setTextColor(android.graphics.Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val subtitle = TextView(this).apply {
            text = "Universal Hotspot Mirroring for GEEPASS, Sony, LG & Samsung TVs"
            textSize = 14f
            setTextColor(android.graphics.Color.parseColor("#9CA3AF"))
            setPadding(0, 8, 0, 48)
        }

        tvStatus = TextView(this).apply {
            text = "Status: Ready • Turn ON Mobile Hotspot first"
            textSize = 15f
            setTextColor(android.graphics.Color.parseColor("#34D399"))
            setPadding(0, 0, 0, 24)
        }

        tvHotspotUrl = TextView(this).apply {
            text = "Open on TV Browser:\nhttp://${getHotspotIpAddress()}:$serverPort"
            textSize = 18f
            setTextColor(android.graphics.Color.parseColor("#60A5FA"))
            setTypeface(android.graphics.Typeface.MONOSPACE)
            setPadding(32, 32, 32, 32)
            setBackgroundColor(android.graphics.Color.parseColor("#161B22"))
        }

        switchZoomMode = Switch(this).apply {
            text = "  Zoom / Video Call Mode (Keep Camera & Mic Free)"
            isChecked = true
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 48, 0, 24)
        }

        switchMuteTvAudio = Switch(this).apply {
            text = "  Use Bluetooth Headset for Audio (Mute TV Speakers)"
            isChecked = false
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 12, 0, 48)
        }

        btnStartMirror = Button(this).apply {
            text = "Start Mirroring to TV"
            textSize = 16f
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(android.graphics.Color.parseColor("#2563EB"))
            setPadding(32, 32, 32, 32)
            setOnClickListener {
                if (!isMirroring) {
                    requestScreenCapture()
                } else {
                    stopMirroring()
                }
            }
        }

        layout.addView(title)
        layout.addView(subtitle)
        layout.addView(tvStatus)
        layout.addView(tvHotspotUrl)
        layout.addView(switchZoomMode)
        layout.addView(switchMuteTvAudio)
        layout.addView(btnStartMirror)
        setContentView(layout)

        projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        ActivityCompat.requestPermissions(
            this,
            arrayOf(android.Manifest.permission.RECORD_AUDIO),
            REQUEST_PERMISSIONS
        )

        startEmbeddedHttpServer()
    }

    private fun requestScreenCapture() {
        val captureIntent = projectionManager.createScreenCaptureIntent()
        startActivityForResult(captureIntent, REQUEST_MEDIA_PROJECTION)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_MEDIA_PROJECTION && resultCode == Activity.RESULT_OK && data != null) {
            mediaProjection = projectionManager.getMediaProjection(resultCode, data)
            isMirroring = true
            btnStartMirror.text = "Stop Mirroring"
            btnStartMirror.setBackgroundColor(android.graphics.Color.parseColor("#DC2626"))
            tvStatus.text = "Status: LIVE • Mirroring to http://${getHotspotIpAddress()}:$serverPort"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !switchMuteTvAudio.isChecked) {
                startMeetingAudioCapture()
            }

            Toast.makeText(
                this,
                "Mirroring active! Open the URL on your GEEPASS TV browser.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(this, "Screen capture permission cancelled.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startMeetingAudioCapture() {
        try {
            val projection = mediaProjection ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .build()

                val audioFormat = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(48000)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()

                val _captureConfig = config
                val _format = audioFormat
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopMirroring() {
        mediaProjection?.stop()
        mediaProjection = null
        isMirroring = false
        btnStartMirror.text = "Start Mirroring to TV"
        btnStartMirror.setBackgroundColor(android.graphics.Color.parseColor("#2563EB"))
        tvStatus.text = "Status: Stopped • Ready"
    }

    private fun startEmbeddedHttpServer() {
        serverExecutor.execute {
            try {
                serverSocket = ServerSocket(serverPort)
                while (!serverSocket!!.isClosed) {
                    val client: Socket = serverSocket!!.accept()
                    handleHttpClient(client)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun handleHttpClient(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val out = PrintWriter(socket.getOutputStream(), true)
            val requestLine = reader.readLine() ?: ""

            if (requestLine.startsWith("GET")) {
                val htmlContent = try {
                    assets.open("tv_receiver.html").bufferedReader().use { it.readText() }
                } catch (e: Exception) {
                    "<html><body style='background:#0a0a0c;color:#fff;font-family:sans-serif;text-align:center;padding:50px;'><h1>SpotCast TV Ready</h1><p>Place tv_receiver.html inside app/src/main/assets/</p></body></html>"
                }

                out.print("HTTP/1.1 200 OK\r\n")
                out.print("Content-Type: text/html; charset=UTF-8\r\n")
                out.print("Content-Length: ${htmlContent.toByteArray().size}\r\n")
                out.print("Connection: close\r\n\r\n")
                out.print(htmlContent)
                out.flush()
            }
            socket.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun getHotspotIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                val name = intf.name.lowercase()
                if (name.contains("ap") || name.contains("wlan") || name.contains("swlan")) {
                    val addrs = intf.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (!addr.isLoopbackAddress && addr is Inet4Address) {
                            return addr.hostAddress ?: "192.168.43.1"
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return "192.168.43.1"
    }

    override fun onDestroy() {
        super.onDestroy()
        stopMirroring()
        try {
            serverSocket?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        serverExecutor.shutdown()
    }
}
