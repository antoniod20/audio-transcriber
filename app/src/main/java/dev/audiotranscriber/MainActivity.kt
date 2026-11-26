package dev.audiotranscriber

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Base64
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private const val API_URL = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent"
// Flash-Lite è il modello principale; Flash resta come riserva se Lite è sovraccarico.
private val MODELS = listOf("gemini-flash-lite-latest", "gemini-flash-latest")
// Errori temporanei: sovraccarico, limite di richieste, errore interno del server.
private val RETRYABLE = setOf(429, 500, 503)

private class ApiException(val code: Int, message: String) : Exception(message)
private const val PROMPT =
    "Trascrivi questo messaggio vocale parola per parola, nella lingua in cui è parlato, " +
        "con la punteggiatura corretta. Rispondi solo con la trascrizione, senza commenti. " +
        "Se non c'è parlato, rispondi \"(nessun parlato)\"."

class MainActivity : Activity() {
    private lateinit var text: TextView
    private lateinit var copy: Button
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val apiKey get() = prefs.getString("key", "").orEmpty()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        text = TextView(this).apply {
            textSize = 17f
            setTextIsSelectable(true)
            setPadding(pad, pad, pad, pad)
        }
        val keyField = EditText(this).apply {
            hint = "Incolla qui la chiave API di Gemini"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(apiKey)
        }
        val save = Button(this).apply { text = "Salva" }
        copy = Button(this).apply {
            text = "Copia"
            isEnabled = false
            setOnClickListener {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Trascrizione", this@MainActivity.text.text))
                Toast.makeText(this@MainActivity, "Copiato", Toast.LENGTH_SHORT).show()
            }
        }
        val close = Button(this).apply { text = "Chiudi"; setOnClickListener { finish() } }
        val keyRow = LinearLayout(this).apply {
            setPadding(pad, 0, pad, 0)
            addView(keyField, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(save)
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(ScrollView(context).apply { addView(text) },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
            addView(keyRow)
            addView(LinearLayout(context).apply { addView(copy); addView(close) })
        })
        window.setLayout(MATCH_PARENT, WRAP_CONTENT)

        val uri = sharedAudio(intent)
        save.setOnClickListener {
            prefs.edit().putString("key", keyField.text.toString().trim()).apply()
            keyRow.visibility = View.GONE
            start(uri)
        }
        if (apiKey.isEmpty()) {
            text.text = "Primo avvio: crea gratis una chiave API su aistudio.google.com " +
                "(Get API key), poi incollala qui sotto."
        } else {
            // Dal launcher la riga della chiave resta visibile per poterla cambiare.
            if (uri != null) keyRow.visibility = View.GONE
            start(uri)
        }
    }

    private fun sharedAudio(intent: Intent): Uri? {
        if (intent.action != Intent.ACTION_SEND) return null
        return if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
    }

    private fun show(msg: String, done: Boolean = false) = runOnUiThread {
        text.text = msg
        copy.isEnabled = done
    }

    private fun start(uri: Uri?) {
        if (uri == null) {
            show("Pronto.\n\nIn WhatsApp tieni premuto un vocale → Condividi → Trascrivi.")
            return
        }
        show("Trascrivo…")
        thread {
            try {
                show(transcribe(uri), done = true)
            } catch (e: Exception) {
                show("Errore: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun transcribe(uri: Uri): String {
        val audio = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        // WhatsApp usa opus in contenitore ogg; Gemini lo accetta come audio/ogg.
        val mime = contentResolver.getType(uri)?.substringBefore(';')
            ?.takeIf { it.startsWith("audio/") && it != "audio/opus" } ?: "audio/ogg"

        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray()
            .put(JSONObject().put("text", PROMPT))
            .put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", mime)
                .put("data", Base64.encodeToString(audio, Base64.NO_WRAP)))))))

        var last: ApiException? = null
        for (model in MODELS) {
            repeat(2) { attempt ->
                try {
                    return call(model, body)
                } catch (e: ApiException) {
                    if (e.code !in RETRYABLE) throw e
                    last = e
                    show("Server occupato, riprovo…")
                    Thread.sleep(2000L * (attempt + 1))
                }
            }
        }
        throw last!!
    }

    private fun call(model: String, body: JSONObject): String {
        val conn = URL(API_URL.format(model)).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        conn.outputStream.use { it.write(body.toString().toByteArray()) }

        val ok = conn.responseCode in 200..299
        val json = JSONObject((if (ok) conn.inputStream else conn.errorStream).bufferedReader().readText())
        if (!ok) throw ApiException(conn.responseCode,
            json.optJSONObject("error")?.optString("message") ?: "HTTP ${conn.responseCode}")

        val parts = json.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        return (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }.trim()
    }
}
