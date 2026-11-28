package com.voicekeyboard.hinditoenglish

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class VoiceTranslateKeyboardService : InputMethodService() {

    private var tvStatus: TextView? = null
    private var btnMic: Button? = null
    private var keysContainer: LinearLayout? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var translator: Translator? = null
    private var isModelReady = false
    private var isListening = false
    private var isShift = false
    private var isSymbols = false
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        setupTranslator()
        setupSpeechRecognizer()
    }

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)
        tvStatus = view.findViewById(R.id.tvStatus)
        btnMic = view.findViewById(R.id.btnMic)
        keysContainer = view.findViewById(R.id.keysContainer)
        val btnSwitch: Button = view.findViewById(R.id.btnSwitch)

        btnMic?.setOnClickListener {
            if (isListening) {
                speechRecognizer?.stopListening()
                isListening = false
                btnMic?.text = "Bolna Shuru Karein (Hindi)"
            } else {
                startHindiListening()
            }
        }

        btnSwitch.setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        renderKeys()
        return view
    }
    private fun renderKeys() {
        val container = keysContainer ?: return
        container.removeAllViews()

        val rows: List<List<Pair<String, Float>>> = if (!isSymbols) {
            val r1 = listOf("q","w","e","r","t","y","u","i","o","p").map {
                (if (isShift) it.uppercase() else it) to 1f
            }
            val r2 = listOf("a","s","d","f","g","h","j","k","l").map {
                (if (isShift) it.uppercase() else it) to 1f
            }
            val r3 = mutableListOf<Pair<String, Float>>().apply {
                add((if (isShift) "SHIFT_ON" else "SHIFT") to 1.4f)
                listOf("z","x","c","v","b","n","m").forEach {
                    add((if (isShift) it.uppercase() else it) to 1f)
                }
                add("DEL" to 1.4f)
            }
            val r4 = listOf("123" to 1.4f, "," to 1f, "SPACE" to 4f, "." to 1f, "SEND" to 1.6f)
            listOf(r1, r2, r3, r4)
        } else {
            val r1 = listOf("1","2","3","4","5","6","7","8","9","0").map { it to 1f }
            val r2 = listOf("@","#","₹","_","&","-","+","(",")","/").map { it to 1f }
            val r3 = listOf("*","\"","'",":",";","!","?").map { it to 1f } + listOf("DEL" to 1.6f)
            val r4 = listOf("ABC" to 1.4f, "," to 1f, "SPACE" to 4f, "." to 1f, "SEND" to 1.6f)
            listOf(r1, r2, r3, r4)
        }

        for (row in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            for ((code, weight) in row) {
                rowLayout.addView(makeKeyButton(code, weight))
            }
            container.addView(rowLayout)
        }
    }

    private fun makeKeyButton(code: String, weight: Float): Button {
        val label = when (code) {
            "SHIFT" -> "⇧"
            "SHIFT_ON" -> "⬆"
            "DEL" -> "⌫"
            "SPACE" -> "Space"
            "SEND" -> "↵"
            else -> code
        }
        val bgColor = when (code) {
            "SEND" -> "#A6E3A1"
            "SHIFT_ON" -> "#89B4FA"
            "DEL", "SHIFT", "123", "ABC" -> "#45475A"
            else -> "#313244"
        }
        val txtColor = if (code == "SEND" || code == "SHIFT_ON") "#11111B" else "#FFFFFF"

        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = if (code.length > 1) 13f else 16f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(txtColor))
            setPadding(0, 0, 0, 0)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(Color.parseColor(bgColor))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(42), weight).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            setOnClickListener { handleKeyPress(code) }
        }
    }

    private fun handleKeyPress(code: String) {
        when (code) {
            "SHIFT", "SHIFT_ON" -> {
                isShift = !isShift
                renderKeys()
            }
            "123" -> {
                isSymbols = true
                renderKeys()
            }
            "ABC" -> {
                isSymbols = false
                renderKeys()
            }
            "DEL" -> {
                val selected = currentInputConnection?.getSelectedText(0)
                if (selected.isNullOrEmpty()) {
                    currentInputConnection?.deleteSurroundingText(1, 0)
                } else {
                    currentInputConnection?.commitText("", 1)
                }
            }
            "SPACE" -> currentInputConnection?.commitText(" ", 1)
            "SEND" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            else -> {
                currentInputConnection?.commitText(code, 1)
                if (isShift && !isSymbols) {
                    isShift = false
                    renderKeys()
                }
            }
        }
    }
    private fun setupTranslator() {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.HINDI)
            .setTargetLanguage(TranslateLanguage.ENGLISH)
            .build()
        translator = Translation.getClient(options)
        val conditions = DownloadConditions.Builder().build()
        translator?.downloadModelIfNeeded(conditions)
            ?.addOnSuccessListener { isModelReady = true }
    }

    private fun setupSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            tvStatus?.text = "Google Voice Typing available nahi hai"
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                tvStatus?.text = "Sun raha hoon... Hindi me bolein"
                btnMic?.text = "Stop"
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isListening = false
                tvStatus?.text = "Translate ho raha hai..."
                btnMic?.text = "Bolna Shuru Karein (Hindi)"
            }
            override fun onError(error: Int) {
                isListening = false
                btnMic?.text = "Bolna Shuru Karein (Hindi)"
                tvStatus?.text = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Awaaz samajh nahi aayi, dobara bolein"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Kuch sunai nahi diya, dobara bolein"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Internet slow/band hai"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "App kholkar Mic permission dein"
                    else -> "Voice error ($error), dobara try karein"
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) {
                    tvStatus?.text = "Sun raha hoon: $partial"
                }
            }
            override fun onResults(results: Bundle?) {
                val hindiText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!hindiText.isNullOrBlank()) {
                    translateAndType(hindiText)
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startHindiListening() {
        val hasPermission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            tvStatus?.text = "Pehle App kholkar Mic Permission dein!"
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speechRecognizer?.startListening(intent)
    }

    private fun translateAndType(hindiText: String) {
        tvStatus?.text = "Hindi: $hindiText"
        Thread {
            try {
                val encoded = URLEncoder.encode(hindiText, "UTF-8")
                val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=hi&tl=en&dt=t&q=$encoded")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val sentences = JSONArray(body).getJSONArray(0)
                val sb = StringBuilder()
                for (i in 0 until sentences.length()) {
                    sb.append(sentences.getJSONArray(i).getString(0))
                }
                val englishText = sb.toString().trim()
                if (englishText.isNotEmpty()) {
                    mainHandler.post {
                        currentInputConnection?.commitText("$englishText ", 1)
                        tvStatus?.text = "$hindiText -> $englishText"
                    }
                    return@Thread
                }
            } catch (_: Exception) {
            }
            mainHandler.post { translateOfflineFallback(hindiText) }
        }.start()
    }

    private fun translateOfflineFallback(hindiText: String) {
        if (!isModelReady) {
            currentInputConnection?.commitText("$hindiText ", 1)
            tvStatus?.text = "Internet off hai, Hindi typed"
            return
        }
        translator?.translate(hindiText)
            ?.addOnSuccessListener { englishText ->
                currentInputConnection?.commitText("$englishText ", 1)
                tvStatus?.text = "$hindiText -> $englishText"
            }
            ?.addOnFailureListener {
                currentInputConnection?.commitText("$hindiText ", 1)
            }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
        translator?.close()
    }
}
