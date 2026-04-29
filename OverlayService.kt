package com.lordsmobileai

import android.app.*
import android.content.*
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.Base64
import android.view.*
import android.view.animation.AnimationUtils
import android.widget.*
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class OverlayService : Service() {

    companion object {
        var isRunning = false
        const val CHANNEL_ID = "lords_ai_channel"
        const val NOTIF_ID = 1
        // How often to auto-capture a screen frame (seconds)
        const val CAPTURE_INTERVAL_SEC = 8L
    }

    // ── Android system handles ──────────────────────────────────────────────
    private lateinit var windowManager: WindowManager
    private lateinit var mediaProjection: MediaProjection
    private lateinit var imageReader: ImageReader
    private lateinit var virtualDisplay: VirtualDisplay

    // ── Overlay views ───────────────────────────────────────────────────────
    private lateinit var bubbleView: View
    private var chatPanelView: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams

    // ── Chat state ──────────────────────────────────────────────────────────
    private val conversationHistory = mutableListOf<JSONObject>()
    private var lastCapturedBase64: String? = null
    private val coroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // ── HTTP client ─────────────────────────────────────────────────────────
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    // ── Display metrics ─────────────────────────────────────────────────────
    private var screenWidth = 0
    private var screenHeight = 0
    private var screenDensity = 0

    // ────────────────────────────────────────────────────────────────────────
    override fun onCreate() {
        super.onCreate()
        isRunning = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()

        val metrics = resources.displayMetrics
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        screenDensity = metrics.densityDpi
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Show persistent notification (required for foreground service)
        startForeground(NOTIF_ID, buildNotification())

        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: return START_NOT_STICKY
        val data = intent.getParcelableExtra<Intent>("data") ?: return START_NOT_STICKY

        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = mgr.getMediaProjection(resultCode, data)

        setupScreenCapture()
        showBubble()
        startAutoCapture()

        return START_STICKY
    }

    // ── Screen capture setup ────────────────────────────────────────────────
    private fun setupScreenCapture() {
        imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection.createVirtualDisplay(
            "LordsAICapture",
            screenWidth, screenHeight, screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader.surface, null, null
        )
    }

    private fun captureScreen(): Bitmap? {
        val image = imageReader.acquireLatestImage() ?: return null
        return try {
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * screenWidth

            val bitmap = Bitmap.createBitmap(
                screenWidth + rowPadding / pixelStride,
                screenHeight, Bitmap.Config.ARGB_8888
            )
            bitmap.copyPixelsFromBuffer(buffer)
            // Crop to exact screen size & scale down for API efficiency
            val cropped = Bitmap.createBitmap(bitmap, 0, 0, screenWidth, screenHeight)
            val scaled = Bitmap.createScaledBitmap(cropped, 720, (720f * screenHeight / screenWidth).toInt(), true)
            bitmap.recycle()
            cropped.recycle()
            scaled
        } finally {
            image.close()
        }
    }

    private fun bitmapToBase64(bmp: Bitmap): String {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 75, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    // ── Auto-capture loop ───────────────────────────────────────────────────
    private fun startAutoCapture() {
        coroutineScope.launch {
            while (isRunning) {
                delay(CAPTURE_INTERVAL_SEC * 1000)
                withContext(Dispatchers.IO) {
                    captureScreen()?.let { bmp ->
                        lastCapturedBase64 = bitmapToBase64(bmp)
                        bmp.recycle()
                    }
                }
            }
        }
    }

    // ── Floating bubble ─────────────────────────────────────────────────────
    private fun showBubble() {
        bubbleView = LayoutInflater.from(this).inflate(R.layout.bubble_overlay, null)

        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 20
            y = screenHeight / 3
        }

        // Drag to reposition
        var initialX = 0; var initialY = 0
        var touchX = 0f; var touchY = 0f
        var isDragging = false

        bubbleView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = bubbleParams.x; initialY = bubbleParams.y
                    touchX = event.rawX; touchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) isDragging = true
                    bubbleParams.x = initialX + dx
                    bubbleParams.y = initialY + dy
                    windowManager.updateViewLayout(bubbleView, bubbleParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) toggleChatPanel()
                    true
                }
                else -> false
            }
        }

        windowManager.addView(bubbleView, bubbleParams)
    }

    // ── Chat panel ──────────────────────────────────────────────────────────
    private fun toggleChatPanel() {
        if (chatPanelView != null) {
            closeChatPanel()
        } else {
            openChatPanel()
        }
    }

    private fun openChatPanel() {
        val panel = LayoutInflater.from(this).inflate(R.layout.chat_panel, null)
        chatPanelView = panel

        val params = WindowManager.LayoutParams(
            (screenWidth * 0.92f).toInt(),
            (screenHeight * 0.55f).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 80
        }

        val chatList = panel.findViewById<LinearLayout>(R.id.chatMessages)
        val etInput = panel.findViewById<EditText>(R.id.etInput)
        val btnSend = panel.findViewById<ImageButton>(R.id.btnSend)
        val btnCapture = panel.findViewById<ImageButton>(R.id.btnCapture)
        val btnClose = panel.findViewById<ImageButton>(R.id.btnClose)
        val scrollView = panel.findViewById<ScrollView>(R.id.scrollView)
        val tvCapStatus = panel.findViewById<TextView>(R.id.tvCaptureStatus)

        // Update capture status
        tvCapStatus.text = if (lastCapturedBase64 != null) "📸 Screen captured" else "⏳ Waiting for capture…"

        // Restore previous messages
        conversationHistory.forEach { msg ->
            if (msg.getString("role") == "user") {
                addChatBubble(chatList, scrollView, msg.getJSONArray("content")
                    .getJSONObject(0).optString("text", "[screenshot]"), isUser = true)
            } else {
                addChatBubble(chatList, scrollView,
                    msg.getJSONArray("content").getJSONObject(0).getString("text"), isUser = false)
            }
        }

        // Manual capture button
        btnCapture.setOnClickListener {
            coroutineScope.launch {
                val bmp = withContext(Dispatchers.IO) { captureScreen() }
                if (bmp != null) {
                    lastCapturedBase64 = withContext(Dispatchers.IO) { bitmapToBase64(bmp) }
                    bmp.recycle()
                    tvCapStatus.text = "📸 Screen just captured!"
                    Toast.makeText(this@OverlayService, "Screen captured!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        btnSend.setOnClickListener {
            val text = etInput.text.toString().trim()
            if (text.isEmpty()) return@setOnClickListener
            etInput.setText("")
            sendMessage(text, chatList, scrollView, tvCapStatus)
        }

        btnClose.setOnClickListener { closeChatPanel() }

        windowManager.addView(panel, params)
    }

    private fun closeChatPanel() {
        chatPanelView?.let {
            windowManager.removeView(it)
            chatPanelView = null
        }
    }

    // ── Message sending ─────────────────────────────────────────────────────
    private fun sendMessage(
        userText: String,
        chatList: LinearLayout,
        scrollView: ScrollView,
        tvCapStatus: TextView
    ) {
        addChatBubble(chatList, scrollView, userText, isUser = true)

        // Build user message — attach screenshot if available
        val userContent = JSONArray()
        lastCapturedBase64?.let { b64 ->
            userContent.put(JSONObject().apply {
                put("type", "image")
                put("source", JSONObject().apply {
                    put("type", "base64")
                    put("media_type", "image/jpeg")
                    put("data", b64)
                })
            })
        }
        userContent.put(JSONObject().apply {
            put("type", "text")
            put("text", userText)
        })

        conversationHistory.add(JSONObject().apply {
            put("role", "user")
            put("content", userContent)
        })

        // Loading indicator
        val loadingBubble = addChatBubble(chatList, scrollView, "⚔️ Analyzing…", isUser = false)

        coroutineScope.launch {
            val reply = withContext(Dispatchers.IO) { callClaudeAPI() }
            chatList.removeView(loadingBubble)

            val assistantMsg = reply ?: "❌ Could not reach AI. Check your API key and internet."
            addChatBubble(chatList, scrollView, assistantMsg, isUser = false)

            conversationHistory.add(JSONObject().apply {
                put("role", "assistant")
                put("content", JSONArray().put(JSONObject().apply {
                    put("type", "text")
                    put("text", assistantMsg)
                }))
            })

            // Clear screenshot after use to avoid sending stale frames
            lastCapturedBase64 = null
            tvCapStatus.text = "⏳ Waiting for next capture…"
        }
    }

    // ── Claude API call ─────────────────────────────────────────────────────
    private fun callClaudeAPI(): String? {
        val prefs = getSharedPreferences("lords_ai", MODE_PRIVATE)
        val apiKey = prefs.getString("api_key", "") ?: return null

        val body = JSONObject().apply {
            put("model", "claude-opus-4-5")
            put("max_tokens", 1024)
            put("system", """
                You are an elite Lords Mobile game analyst AI coach.
                You watch the player's screen in real-time and help them improve.
                
                When given a screenshot, analyze:
                🗺️ SITUATION: What screen/mode is visible (map, battle, castle, research, guild fest, KVK, etc.)
                📊 KEY INFO: Resources, troop counts, timers, stats visible on screen
                ⚔️ STRATEGY: Tactical advice specific to what you see
                💡 NEXT MOVE: Concrete recommendation for what to do next
                
                When chatting without a screenshot, draw on your Lords Mobile expertise:
                - Rally mechanics & troop compositions
                - Research priority trees
                - Hero skill builds & lineups  
                - KVK & Guild Fest strategies
                - Resource management & shield timing
                - Tile hitting & migration
                
                Be concise, specific, and tactical. Use emojis to make responses scannable on mobile.
                Reference previous observations in the conversation to build understanding of the player's game.
            """.trimIndent())
            put("messages", conversationHistory)
        }

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("content-type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return try {
            val response = httpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: return null
            val json = JSONObject(responseBody)
            json.getJSONArray("content").getJSONObject(0).getString("text")
        } catch (e: Exception) {
            null
        }
    }

    // ── Chat bubble helper ──────────────────────────────────────────────────
    private fun addChatBubble(
        container: LinearLayout,
        scrollView: ScrollView,
        text: String,
        isUser: Boolean
    ): TextView {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(if (isUser) Color.WHITE else Color.parseColor("#E8F4FD"))
            setPadding(28, 18, 28, 18)

            val bg = GradientDrawable().apply {
                cornerRadii = if (isUser)
                    floatArrayOf(24f, 24f, 4f, 4f, 24f, 24f, 24f, 24f)
                else
                    floatArrayOf(4f, 4f, 24f, 24f, 24f, 24f, 24f, 24f)
                setColor(if (isUser) Color.parseColor("#C0392B") else Color.parseColor("#1A2744"))
            }
            background = bg
        }

        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = 10
            bottomMargin = 4
            marginStart = if (isUser) 80 else 12
            marginEnd = if (isUser) 12 else 80
            gravity = if (isUser) Gravity.END else Gravity.START
        }

        container.addView(tv, lp)
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
        return tv
    }

    // ── Lifecycle ───────────────────────────────────────────────────────────
    override fun onDestroy() {
        isRunning = false
        coroutineScope.cancel()
        if (::virtualDisplay.isInitialized) virtualDisplay.release()
        if (::mediaProjection.isInitialized) mediaProjection.stop()
        if (::bubbleView.isInitialized) windowManager.removeView(bubbleView)
        closeChatPanel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null

    // ── Notification ────────────────────────────────────────────────────────
    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this, 0,
            Intent(this, OverlayService::class.java).apply { action = "STOP" },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("⚔️ Lords AI Observer")
            .setContentText("Watching your game — tap bubble to chat")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Lords AI Observer",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Lords Mobile AI game observer service" }
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }
}
