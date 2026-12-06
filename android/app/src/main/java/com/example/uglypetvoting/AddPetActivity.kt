package com.example.uglypetvoting

import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.android.volley.*
import com.android.volley.toolbox.HttpHeaderParser
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

class AddPetActivity : AppCompatActivity() {
    private var photo: Uri? = null
    private lateinit var preview: ImageView
    private lateinit var name: EditText
    private lateinit var uploadButton: Button
    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            photo = uri
            preview.setImageURI(uri)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_pet)
        preview = findViewById(R.id.preview)
        name = findViewById(R.id.petName)
        uploadButton = findViewById(R.id.uploadButton)
        photo = savedInstanceState?.getString("photo")?.let { Uri.parse(it) }
        photo?.let { preview.setImageURI(it) }
        findViewById<Button>(R.id.chooseButton).setOnClickListener {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
        uploadButton.setOnClickListener { upload() }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("photo", photo?.toString())
        super.onSaveInstanceState(outState)
    }
    private fun upload() {
        val uri = photo
        val petName = name.text.toString().trim()
        if (uri == null || petName.isEmpty() || petName.length > 100) {
            Toast.makeText(this, "Enter a valid name and choose a photo.", Toast.LENGTH_LONG).show()
            return
        }
        uploadButton.isEnabled = false
        // Read the selected file off the UI thread.
        Thread {
            try {
                val mime = contentResolver.getType(uri) ?: ""
                val ext = when (mime) {
                    "image/jpeg" -> "jpg"
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    else -> throw IllegalArgumentException("Choose a JPG, PNG or WebP photo.")
                }
                val bytes = contentResolver.openInputStream(uri)?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n == -1) break
                        if (output.size() + n > 5 * 1024 * 1024) throw IllegalArgumentException("Photo must be 5 MB or smaller.")
                        output.write(buffer, 0, n)
                    }
                    output.toByteArray()
                } ?: throw IllegalArgumentException("Could not open photo.")
                val boundary = UUID.randomUUID().toString()
                val body = ByteArrayOutputStream().apply {
                    write(("--$boundary\r\nContent-Disposition: form-data; name=\"name\"\r\n\r\n$petName\r\n").toByteArray())
                    write(("--$boundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"pet.$ext\"\r\nContent-Type: $mime\r\n\r\n").toByteArray())
                    write(bytes)
                    write("\r\n--$boundary--\r\n".toByteArray())
                }.toByteArray()
                runOnUiThread {
                    val request = object : Request<JSONObject>(Request.Method.POST, Api.BASE_URL + "/api/pets", Response.ErrorListener {
                        uploadButton.isEnabled = true
                        Api.error(this@AddPetActivity, it)
                    }) {
                        override fun getHeaders(): MutableMap<String, String> = Api.headers(this@AddPetActivity)
                        override fun getBodyContentType() = "multipart/form-data; boundary=$boundary"
                        override fun getBody() = body
                        override fun parseNetworkResponse(response: NetworkResponse): Response<JSONObject> = try {
                            Response.success(JSONObject(String(response.data, Charsets.UTF_8)), HttpHeaderParser.parseCacheHeaders(response))
                        } catch (e: Exception) { Response.error(ParseError(e)) }
                        override fun deliverResponse(response: JSONObject) {
                            Toast.makeText(this@AddPetActivity, "Pet uploaded!", Toast.LENGTH_SHORT).show()
                            finish()
                        }
                    }
                    request.setShouldCache(false)
                    request.retryPolicy = DefaultRetryPolicy(30000, 0, 1f)
                    Api.queue(this).add(request)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    uploadButton.isEnabled = true
                    Toast.makeText(this, e.message ?: "Could not upload photo.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}
