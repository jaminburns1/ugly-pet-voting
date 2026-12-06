package com.example.uglypetvoting

import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.android.volley.Request
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private lateinit var username: EditText
    private lateinit var password: EditText
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        username = findViewById(R.id.username)
        password = findViewById(R.id.password)
        findViewById<Button>(R.id.signInButton).setOnClickListener { authenticate("login") }
        findViewById<Button>(R.id.registerButton).setOnClickListener { authenticate("register") }
    }
    private fun authenticate(action: String) {
        val data = JSONObject()
        data.put("username", username.text.toString())
        data.put("password", password.text.toString())
        Api.request(this, Request.Method.POST, "/api/auth/$action", data, false) { response ->
            getSharedPreferences("session", MODE_PRIVATE).edit().putString("token", response.getString("token")).apply()
            startActivity(Intent(this, FeedActivity::class.java))
            finish()
        }
    }
}
