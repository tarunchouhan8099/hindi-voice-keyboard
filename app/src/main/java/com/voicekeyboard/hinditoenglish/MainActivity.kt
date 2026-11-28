package com.voicekeyboard.hinditoenglish

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) downloadHindiEnglishModel()
            else tvStatus.text = "Mic permission ke bina voice typing nahi chalegi!"
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvSetupStatus)
        val btnPermission: Button = findViewById(R.id.btnPermission)
        val btnEnableKeyboard: Button = findViewById(R.id.btnEnableKeyboard)
        val btnSelectKeyboard: Button = findViewById(R.id.btnSelectKeyboard)
        val etApiKey: EditText = findViewById(R.id.etApiKey)
        val btnSaveKey: Button = findViewById(R.id.btnSaveKey)

        val prefs = getSharedPreferences("VoiceKeyboardPrefs", Context.MODE_PRIVATE)
        etApiKey.setText(prefs.getString("gemini_key", ""))

        btnPermission.setOnClickListener {
            requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        btnEnableKeyboard.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        btnSelectKeyboard.setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
        btnSaveKey.setOnClickListener {
            prefs.edit().putString("gemini_key", etApiKey.text.toString().trim()).apply()
            tvStatus.text = "AI Key Saved!"
        }
    }

    private fun downloadHindiEnglishModel() {
        tvStatus.text = "Offline model download ho raha hai (~30MB)..."
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.HINDI)
            .setTargetLanguage(TranslateLanguage.ENGLISH)
            .build()
        Translation.getClient(options)
            .downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener { tvStatus.text = "Setup Ready! Ab Step 2 aur 3 karein." }
            .addOnFailureListener { e -> tvStatus.text = "Offline model skip (Online chalega): ${e.message}" }
    }
}
