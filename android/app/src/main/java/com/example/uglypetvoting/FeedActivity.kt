package com.example.uglypetvoting

import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.android.volley.Request
import com.squareup.picasso.Picasso

class FeedActivity : AppCompatActivity() {
    private lateinit var petList: LinearLayout
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_feed)
        petList = findViewById(R.id.petList)
        findViewById<Button>(R.id.addPetButton).setOnClickListener { startActivity(Intent(this, AddPetActivity::class.java)) }
        findViewById<Button>(R.id.leaderboardButton).setOnClickListener { startActivity(Intent(this, LeaderboardActivity::class.java)) }
        findViewById<Button>(R.id.signOutButton).setOnClickListener {
            getSharedPreferences("session", MODE_PRIVATE).edit().clear().apply()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }
    override fun onResume() {
        super.onResume()
        loadPets()
    }
    private fun loadPets() {
        Api.request(this, Request.Method.GET, "/api/pets") { response ->
            petList.removeAllViews()
            val items = response.getJSONArray("items")
            if (items.length() == 0) petList.addView(TextView(this).apply { text = "No pets yet." })
            for (i in 0 until items.length()) {
                val pet = items.getJSONObject(i)
                val id = pet.getInt("id")
                val title = TextView(this).apply { text = pet.getString("name"); textSize = 24f }
                val image = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, (220 * resources.displayMetrics.density).toInt())
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                Picasso.get().load(Api.BASE_URL + pet.getString("imageUrl")).fit().centerInside().into(image)
                val count = TextView(this).apply { text = "Votes: ${pet.getInt("voteCount")}" }
                val button = Button(this).apply { text = "Vote Ugly" }
                button.setOnClickListener {
                    Api.request(this, Request.Method.PUT, "/api/pets/$id/vote") { updated ->
                        count.text = "Votes: ${updated.getInt("voteCount")}" 
                    }
                }
                petList.addView(title); petList.addView(image); petList.addView(count); petList.addView(button)
            }
        }
    }
}
