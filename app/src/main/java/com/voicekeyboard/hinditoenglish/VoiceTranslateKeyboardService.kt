package com.voicekeyboard.hinditoenglish

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class VoiceTranslateKeyboardService : InputMethodService() {

    private var tvStatus: TextView? = null
    private var btnTone: TextView? = null
    private var btnMic: TextView? = null
    private var keysContainer: LinearLayout? = null
    private var toneOverlay: FrameLayout? = null
    private var toneCard: LinearLayout? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var translator: Translator? = null
    private var isModelReady = false
    private var isListening = false
    private var isShift = false
    private var isSymbols = false
    private var isEmojiMode = false
    private var selectedTone = "Professional"
    private val tones = listOf("Neutral", "Professional", "Friendly", "Casual")
    private val mainHandler = Handler(Looper.getMainLooper())
    private var deleteRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("VoiceKeyboardPrefs", Context.MODE_PRIVATE)
        selectedTone = prefs.getString("selected_tone", "Professional") ?: "Professional"
        setupTranslator()
        setupSpeechRecognizer()
    }

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)
        tvStatus = view.findViewById(R.id.tvStatus)
        btnTone = view.findViewById(R.id.btnTone)
        btnMic = view.findViewById(R.id.btnMic)
        keysContainer = view.findViewById(R.id.keysContainer)
        toneOverlay = view.findViewById(R.id.toneOverlay)
        toneCard = view.findViewById(R.id.toneCard)

        btnTone?.background = makePillBg("#FFFFFF", 20)
        btnTone?.text = "$selectedTone  ⌄"
        btnMic?.background = makePillBg("#DE5B33", 20)
        toneCard?.background = makePillBg("#FFFFFF", 14)

        btnTone?.setOnClickListener {
            renderToneMenu()
            toneOverlay?.visibility = if (toneOverlay?.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        toneOverlay?.setOnClickListener { toneOverlay?.visibility = View.GONE }

        btnMic?.setOnClickListener {
            if (isListening) {
                speechRecognizer?.stopListening()
                isListening = false
                updateMicButton(false)
            } else {
                startHindiListening()
            }
        }

        renderKeys()
        return view
    }
    private fun renderToneMenu() {
        val card = toneCard ?: return
        card.removeAllViews()
        for (tone in tones) {
            val isSelected = tone == selectedTone
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(11), dp(16), dp(11))
                setOnClickListener {
                    selectedTone = tone
                    getSharedPreferences("VoiceKeyboardPrefs", Context.MODE_PRIVATE)
                        .edit().putString("selected_tone", tone).apply()
                    btnTone?.text = "$tone  ⌄"
                    toneOverlay?.visibility = View.GONE
                }
            }
            val label = TextView(this).apply {
                text = tone
                textSize = 15f
                setTextColor(Color.parseColor(if (isSelected) "#DE5B33" else "#1F1D1B"))
                if (isSelected) setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val check = TextView(this).apply {
                text = if (isSelected) "✓" else ""
                textSize = 16f
                setTextColor(Color.parseColor("#DE5B33"))
                setTypeface(null, Typeface.BOLD)
            }
            row.addView(label)
            row.addView(check)
            card.addView(row)
        }
    }

    private fun renderKeys() {
        val container = keysContainer ?: return
        container.removeAllViews()

        if (isEmojiMode) {
            renderEmojiGrid(container)
            return
        }

        val numHints = listOf("1","2","3","4","5","6","7","8","9","0")
        val rows: List<List<Triple<String, String?, Float>>> = if (!isSymbols) {
            val r1 = listOf("q","w","e","r","t","y","u","i","o","p").mapIndexed { idx, ch ->
                Triple(if (isShift) ch.uppercase() else ch, numHints[idx], 1f)
            }
            val r2 = listOf("a","s","d","f","g","h","j","k","l").map {
                Triple(if (isShift) it.uppercase() else it, null, 1f)
            }
            val r3 = mutableListOf<Triple<String, String?, Float>>().apply {
                add(Triple(if (isShift) "SHIFT_ON" else "SHIFT", null, 1.45f))
                listOf("z","x","c","v","b","n","m").forEach {
                    add(Triple(if (isShift) it.uppercase() else it, null, 1f))
                }
                add(Triple("DEL", null, 1.45f))
            }
            val r4 = listOf(
                Triple("?123", null, 1.55f),
                Triple("EMOJI", null, 1.05f),
                Triple("GLOBE", null, 1.05f),
                Triple("SPACE", null, 3.8f),
                Triple(".", ",", 1.05f),
                Triple("SEND", null, 1.5f)
            )
            listOf(r1, r2, r3, r4)
        } else {
            val r1 = numHints.map { Triple(it, null, 1f) }
            val r2 = listOf("@","#","₹","_","&","-","+","(",")","/").map { Triple(it, null, 1f) }
            val r3 = listOf("*","\"","'",":",";","!","?").map { Triple(it, null, 1f) } + listOf(Triple("DEL", null, 1.6f))
            val r4 = listOf(
                Triple("ABC", null, 1.55f),
                Triple("EMOJI", null, 1.05f),
                Triple("GLOBE", null, 1.05f),
                Triple("SPACE", null, 3.8f),
                Triple(",", ".", 1.05f),
                Triple("SEND", null, 1.5f)
            )
            listOf(r1, r2, r3, r4)
        }

        rows.forEachIndexed { rowIdx, row ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val sidePad = if (rowIdx == 1 && !isSymbols) dp(16) else 0
                setPadding(sidePad, 0, sidePad, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            for ((code, hint, weight) in row) {
                rowLayout.addView(makeKeyView(code, hint, weight))
            }
            container.addView(rowLayout)
        }
    }
    private fun renderEmojiGrid(container: LinearLayout) {
        val emojiRows = listOf(
            listOf("😊","😂","❤️","👍","🙏","🔥","🎉","😍"),
            listOf("😭","🤝","✅","👌","😅","🤔","🙌","💯"),
            listOf("😎","🥳","😔","😡","👀","✨","💬","🚀")
        )
        for (eRow in emojiRows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            for (em in eRow) {
                rowLayout.addView(makeKeyView(em, null, 1f))
            }
            container.addView(rowLayout)
        }
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        listOf(
            Triple("ABC_FROM_EMOJI", null, 1.8f),
            Triple("SPACE", null, 4.2f),
            Triple("DEL", null, 1.5f),
            Triple("SEND", null, 1.5f)
        ).forEach { (c, h, w) -> bottomRow.addView(makeKeyView(c, h, w)) }
        container.addView(bottomRow)
    }

    private fun makeKeyView(code: String, hint: String?, weight: Float): FrameLayout {
        val label = when (code) {
            "SHIFT" -> "⇧"
            "SHIFT_ON" -> "⬆"
            "DEL" -> "⌫"
            "EMOJI" -> "☺"
            "GLOBE" -> "🌐"
            "SPACE" -> "Hindi → English"
            "SEND" -> "↵"
            "ABC_FROM_EMOJI" -> "ABC"
            else -> code
        }
        val isOrange = code == "SEND"
        val isAccent = code == "SHIFT_ON"
        val isMod = code in listOf("SHIFT", "DEL", "?123", "ABC", "ABC_FROM_EMOJI", "EMOJI", "GLOBE", ".", ",")
        val bgHex = when {
            isOrange -> "#DE5B33"
            isAccent -> "#E9C4B6"
            isMod -> "#D6CEC4"
            else -> "#FFFFFF"
        }
        val radius = if (code == "SEND" || code == "?123" || code == "ABC") 20 else 8
        val txtColor = if (isOrange) "#FFFFFF" else "#1F1D1B"

        val frame = FrameLayout(this).apply {
            background = makeKeyBg(bgHex, radius)
            layoutParams = LinearLayout.LayoutParams(0, dp(45), weight).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            }
            if (code == "DEL") {
                setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> startDeleteRepeat()
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> stopDeleteRepeat()
                    }
                    true
                }
            } else {
                setOnClickListener { handleKeyPress(code) }
            }
            if (hint != null) {
                setOnLongClickListener {
                    currentInputConnection?.commitText(hint, 1)
                    true
                }
            }
        }

        val mainTxt = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = when {
                code == "SPACE" -> 12f
                code == "?123" || code == "ABC" || code == "ABC_FROM_EMOJI" -> 14f
                else -> 19f
            }
            setTextColor(Color.parseColor(if (code == "SPACE") "#7A7067" else txtColor))
            if (isOrange) setTypeface(null, Typeface.BOLD)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        frame.addView(mainTxt)

        if (hint != null) {
            val hintTxt = TextView(this).apply {
                text = hint
                textSize = 9f
                setTextColor(Color.parseColor("#8C847C"))
                setPadding(0, dp(2), dp(4), 0)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                )
            }
            frame.addView(hintTxt)
        }
        return frame
    }

    private fun deleteOneCharacter() {
        val connection = currentInputConnection ?: return
        val selected = connection.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            connection.commitText("", 1)
        } else {
            connection.deleteSurroundingTextInCodePoints(1, 0)
        }
    }

    private fun startDeleteRepeat() {
        stopDeleteRepeat()
        deleteOneCharacter()

        var interval = 75L
        val repeat = object : Runnable {
            override fun run() {
                deleteOneCharacter()
                interval = (interval - 5L).coerceAtLeast(30L)
                mainHandler.postDelayed(this, interval)
            }
        }
        deleteRunnable = repeat
        mainHandler.postDelayed(repeat, 350L)
    }

    private fun stopDeleteRepeat() {
        deleteRunnable?.let { mainHandler.removeCallbacks(it) }
        deleteRunnable = null
    }

    private fun handleKeyPress(code: String) {
        when (code) {
            "SHIFT", "SHIFT_ON" -> { isShift = !isShift; renderKeys() }
            "?123" -> { isSymbols = true; renderKeys() }
            "ABC" -> { isSymbols = false; renderKeys() }
            "EMOJI" -> { isEmojiMode = true; renderKeys() }
            "ABC_FROM_EMOJI" -> { isEmojiMode = false; renderKeys() }
            "GLOBE" -> {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
            "DEL" -> deleteOneCharacter()
            "SPACE" -> currentInputConnection?.commitText(" ", 1)
            "SEND" -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            else -> {
                currentInputConnection?.commitText(code, 1)
                if (isShift && !isSymbols && !isEmojiMode) {
                    isShift = false
                    renderKeys()
                }
            }
        }
    }
    private fun updateMicButton(listening: Boolean) {
        btnMic?.text = if (listening) "⏹ Stop" else "🎙 Speak"
        btnMic?.background = makePillBg(if (listening) "#B93815" else "#DE5B33", 20)
    }

    private fun setupTranslator() {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.HINDI)
            .setTargetLanguage(TranslateLanguage.ENGLISH)
            .build()
        translator = Translation.getClient(options)
        translator?.downloadModelIfNeeded(DownloadConditions.Builder().build())
            ?.addOnSuccessListener { isModelReady = true }
    }

    private fun setupSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            tvStatus?.text = "Google Voice unavailable"
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                updateMicButton(true)
                tvStatus?.text = "Hindi me bolein..."
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isListening = false
                updateMicButton(false)
                tvStatus?.text = "Translating..."
            }
            override fun onError(error: Int) {
                isListening = false
                updateMicButton(false)
                tvStatus?.text = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Samajh nahi aaya"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Awaaz nahi aayi"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mic permission dein"
                    else -> "Error $error"
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!p.isNullOrBlank()) tvStatus?.text = p
            }
            override fun onResults(results: Bundle?) {
                val hindi = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!hindi.isNullOrBlank()) translateAndType(hindi)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startHindiListening() {
        val hasPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            tvStatus?.text = "App kholkar Mic Permission dein"
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        speechRecognizer?.startListening(intent)
    }

    private fun translateAndType(hindiText: String) {
        tvStatus?.text = "Hindi: $hindiText"
        val apiKey = getSharedPreferences("VoiceKeyboardPrefs", Context.MODE_PRIVATE)
            .getString("gemini_key", "")?.trim().orEmpty()

        Thread {
            if (apiKey.isNotEmpty()) {
                val aiResult = callGeminiTone(hindiText, apiKey)
                if (!aiResult.isNullOrBlank()) {
                    mainHandler.post { commitTranslated(aiResult) }
                    return@Thread
                }
            }
            val gtxResult = callGoogleTranslate(hindiText)
            if (!gtxResult.isNullOrBlank()) {
                val toned = applyToneLocally(gtxResult)
                mainHandler.post { commitTranslated(toned) }
                return@Thread
            }
            mainHandler.post { translateOfflineFallback(hindiText) }
        }.start()
    }

    private fun callGeminiTone(hindiText: String, apiKey: String): String? {
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
            val prompt = "Translate this Hindi/Hinglish speech into natural English in a $selectedTone tone. Output ONLY the translated English sentence: $hindiText"
            val payload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", prompt) })
                        })
                    })
                })
            }
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6000
                readTimeout = 6000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                .getString("text").trim()
        } catch (_: Exception) { null }
    }

    private fun callGoogleTranslate(hindiText: String): String? {
        return try {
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
            val arr = JSONArray(body).getJSONArray(0)
            val sb = StringBuilder()
            for (i in 0 until arr.length()) sb.append(arr.getJSONArray(i).getString(0))
            sb.toString().trim()
        } catch (_: Exception) { null }
    }

    private fun applyToneLocally(text: String): String {
        var res = text.trim()
        if (res.isEmpty()) return res
        res = res.replaceFirstChar { it.uppercase() }
        if (selectedTone == "Professional") {
            res = res.replace("\\bI'm\\b".toRegex(RegexOption.IGNORE_CASE), "I am")
                .replace("\\bdon't\\b".toRegex(RegexOption.IGNORE_CASE), "do not")
                .replace("\\bcan't\\b".toRegex(RegexOption.IGNORE_CASE), "cannot")
                .replace("\\bwon't\\b".toRegex(RegexOption.IGNORE_CASE), "will not")
            if (!res.endsWith(".") && !res.endsWith("?") && !res.endsWith("!")) res += "."
        } else if (selectedTone == "Casual") {
            res = res.replace("\\bI am\\b".toRegex(RegexOption.IGNORE_CASE), "I'm")
                .replace("\\bdo not\\b".toRegex(RegexOption.IGNORE_CASE), "don't")
                .replace("\\bcannot\\b".toRegex(RegexOption.IGNORE_CASE), "can't")
        }
        return res
    }

    private fun translateOfflineFallback(hindiText: String) {
        if (!isModelReady) {
            commitTranslated(hindiText)
            return
        }
        translator?.translate(hindiText)
            ?.addOnSuccessListener { commitTranslated(applyToneLocally(it)) }
            ?.addOnFailureListener { commitTranslated(hindiText) }
    }

    private fun commitTranslated(englishText: String) {
        currentInputConnection?.commitText("$englishText ", 1)
        tvStatus?.text = englishText
    }

    private fun makePillBg(hex: String, radiusDp: Int): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(hex))
        }
    }

    private fun makeKeyBg(hex: String, radiusDp: Int): Drawable {
        val shadow = GradientDrawable().apply {
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor("#CFC6BC"))
        }
        val top = GradientDrawable().apply {
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(hex))
        }
        return LayerDrawable(arrayOf(shadow, top)).apply {
            setLayerInset(1, 0, 0, 0, dp(1))
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
        translator?.close()
    }
}
