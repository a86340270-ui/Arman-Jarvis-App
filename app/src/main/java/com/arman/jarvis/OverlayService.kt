package com.arman.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

class OverlayService : Service(), TextToSpeech.OnInitListener {

    private lateinit var windowManager: WindowManager
    private lateinit var micButton: Button
    private lateinit var tts: TextToSpeech
    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val client = OkHttpClient()
    private val models = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-3.8-flash")
    private val history = mutableListOf<String>()

    override fun onCreate() {
        super.onCreate()
        startForegroundServiceNotification()
        tts = TextToSpeech(this, this)
        setupOverlayButton()
        setupSpeechRecognizer()
    }

    private fun startForegroundServiceNotification() {
        val channelId = "jarvis_channel"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Arman Jarvis", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Arman Jarvis सक्रिय है")
            .setContentText("बात करने के लिए फ्लोटिंग बटन दबाएं")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(1, notification)
        }
    }

    private fun setupOverlayButton() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        micButton = Button(this).apply {
            text = "JARVIS"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#6A1B9A"))
            setPadding(28, 18, 28, 18)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 300
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f

        micButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX - (event.rawX - touchX).toInt()
                    params.y = initialY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(micButton, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (Math.abs(event.rawX - touchX) < 15 && Math.abs(event.rawY - touchY) < 15) {
                        startListening()
                    }
                    true
                }
                else -> false
            }
        }
        windowManager.addView(micButton, params)
    }

    private fun setupSpeechRecognizer() {
        mainHandler.post {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    micButton.text = "सुन रहा हूँ..."
                    micButton.setBackgroundColor(Color.parseColor("#D81B60"))
                }
                override fun onResults(results: Bundle?) {
                    micButton.text = "JARVIS"
                    micButton.setBackgroundColor(Color.parseColor("#6A1B9A"))
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!spoken.isNullOrBlank()) {
                        askGemini(spoken, 0)
                    }
                }
                override fun onError(error: Int) {
                    micButton.text = "JARVIS"
                    micButton.setBackgroundColor(Color.parseColor("#6A1B9A"))
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun startListening() {
        mainHandler.post {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            }
            speechRecognizer?.startListening(intent)
        }
    }

    private fun askGemini(command: String, modelIdx: Int) {
        val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
        val apiKey = prefs.getString("gemini_key", "") ?: ""
        if (apiKey.isBlank()) {
            speak("कृपया ऐप में अपनी Gemini API Key सेव करें।")
            return
        }
        if (modelIdx >= models.size) {
            speak("अभी जवाब नहीं मिल पाया।")
            return
        }

        val screenData = JarvisAccessibilityService.instance?.getScreenElements() ?: "Accessibility बंद है"
        val recent = history.takeLast(6).joinToString("\n")
        val prompt = """
तुम अरमान के फोन के पर्सनल हिंदी AI एजेंट 'जार्विस' हो।
पिछली बातचीत: $recent
वर्तमान स्क्रीन के बटन और कोऑर्डिनेट्स:
$screenData

अरमान का नया कमांड: "$command"

केवल शुद्ध JSON में जवाब दो (बिना ```json के):
{
  "action": "chat | open_url | search_google | search_youtube | tap_text | tap_xy | type | scroll_down | back | home",
  "value": "URL, सर्च शब्द, बटन का टेक्स्ट या टाइप करने का टेक्स्ट",
  "x": 0,
  "y": 0,
  "reply": "हिंदी में दोस्ताना और छोटा जवाब"
}
""".trimIndent()

        val bodyJson = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", prompt))
            )))
        }

        val req = Request.Builder()
            .url("[https://generativelanguage.googleapis.com/v1beta/models/$](https://generativelanguage.googleapis.com/v1beta/models/$){models[modelIdx]}:generateContent?key=$apiKey")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                askGemini(command, modelIdx + 1)
            }
            override fun onResponse(call: Call, response: Response) {
                val res = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    askGemini(command, modelIdx + 1)
                    return
                }
                try {
                    val txt = JSONObject(res).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                        .getString("text").replace("```json", "").replace("```", "").trim()
                    val cmd = JSONObject(txt)
                    val reply = cmd.optString("reply", "")
                    history.add("अरमान: $command | जार्विस: $reply")
                    mainHandler.post { executeCmd(cmd) }
                } catch (e: Exception) {
                    askGemini(command, modelIdx + 1)
                }
            }
        })
    }

    private fun executeCmd(cmd: JSONObject) {
        val acc = JarvisAccessibilityService.instance
        val action = cmd.optString("action", "chat")
        val value = cmd.optString("value", "")
        val reply = cmd.optString("reply", "")

        if (reply.isNotBlank()) speak(reply)

        when (action) {
            "open_url" -> acc?.openUrl(value)
            "search_google" -> acc?.openUrl("[https://www.google.com/search?q=](https://www.google.com/search?q=)" + Uri.encode(value))
            "search_youtube" -> acc?.openUrl("[https://www.youtube.com/results?search_query=](https://www.youtube.com/results?search_query=)" + Uri.encode(value))
            "tap_text" -> if (acc?.tapByText(value) == false) speak("यह बटन स्क्रीन पर नहीं मिला")
            "tap_xy" -> acc?.tapAt(cmd.optInt("x").toFloat(), cmd.optInt("y").toFloat())
            "type" -> acc?.typeText(value)
            "scroll_down" -> acc?.scrollDown()
            "back" -> acc?.goBack()
            "home" -> acc?.goHome()
        }
    }

    private fun speak(text: String) {
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_tts")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("hi", "IN")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::micButton.isInitialized) windowManager.removeView(micButton)
        speechRecognizer?.destroy()
        tts.shutdown()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}.url("https://generativelanguage.googleapis.com/v1beta/models/${models[modelIdx]}:generateContent?key=$apiKey")
"search_google" -> acc?.openUrl("https://www.google.com/search?q=" + Uri.encode(value))
"search_youtube" -> acc?.openUrl("https://www.youtube.com/results?search_query=" + Uri.encode(value))

