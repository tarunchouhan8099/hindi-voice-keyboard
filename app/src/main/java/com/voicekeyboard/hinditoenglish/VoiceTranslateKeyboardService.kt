package com.voicekeyboard.hinditoenglish

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions

class VoiceTranslateKeyboardService : InputMethodService() {

    private var tvStatus: TextView? = null
    private var btnMic: Button? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var translator: Translator? = null
    private var isModelReady = false
    private var isListening = false

    override fun onCreate() {
        super.onCreate()
        setupTranslator()
        setupSpeechRecognizer()
    }

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)
        tvStatus = view.findViewById(R.id.tvStatus)
        btnMic = view.findViewById(R.id.btnMic)

        val btnSwitch: Button = view.findViewById(R.id.btnSwitch)
        val btnSpace: Button = view.findViewById(R.id.btnSpace)
        val btnBackspace: Button = view.findViewById(R.id.btnBackspace)
        val btnEnter: Button = view.findViewById(R.id.btnEnter)

        btnMic?.setOnClickListener {
            if (isListening) {
                speechRecognizer?.stopListening()
                isListening = false
                btnMic?.text = "Bolna Shuru Karein (Hindi)"
            } else {
                startHindiListening()
            }
        }

        btnSpace.setOnClickListener {
            currentInputConnection?.commitText(" ", 1)
        }

        btnBackspace.setOnClickListener {
            val selected = currentInputConnection?.getSelectedText(0)
            if (selected.isNullOrEmpty()) {
                currentInputConnection?.deleteSurroundingText(1, 0)
            } else {
                currentInputConnection?.commitText("", 1)
            }
        }

        btnEnter.setOnClickListener {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }

        btnSwitch.setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        return view
    }
    private fun setupTranslator() {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.HINDI)
            .setTargetLanguage(TranslateLanguage.ENGLISH)
            .build()
        translator = Translation.getClient(options)

        val conditions = DownloadConditions.Builder().build()
        translator?.downloadModelIfNeeded(conditions)
            ?.addOnSuccessListener {
                isModelReady = true
            }
            ?.addOnFailureListener {
                isModelReady = false
            }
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
                tvStatus?.text = "Awaaz samajh nahi aayi, dobara bolein."
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val hindiText = matches?.firstOrNull()
                if (!hindiText.isNullOrBlank()) {
                    translateAndType(hindiText)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {}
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

        if (!isModelReady) {
            tvStatus?.text = "Model download ho raha hai, internet on rakhein..."
            setupTranslator()
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
        }
        speechRecognizer?.startListening(intent)
    }

    private fun translateAndType(hindiText: String) {
        tvStatus?.text = "Hindi: $hindiText"
        translator?.translate(hindiText)
            ?.addOnSuccessListener { englishText ->
                currentInputConnection?.commitText("$englishText ", 1)
                tvStatus?.text = "Typed: $englishText"
            }
            ?.addOnFailureListener { e ->
                tvStatus?.text = "Translation error: ${e.message}"
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
        translator?.close()
    }
}
