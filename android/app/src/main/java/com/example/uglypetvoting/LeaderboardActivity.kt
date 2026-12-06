package com.example.uglypetvoting

import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.android.volley.Request
import com.squareup.picasso.Picasso

class LeaderboardActivity : AppCompatActivity() {
    private lateinit var petList: LinearLayout
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_leaderboard)
        petList = findViewById(R.id.petList)
        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
    }
    override fun onResume() {
        super.onResume()
        Api.request(this, Request.Method.GET, "/api/leaderboard") { response ->
            petList.removeAllViews()
            val items = response.getJSONArray("items")
            for (i in 0 until items.length()) {
                val pet = items.getJSONObject(i)
                val title = TextView(this).apply { text = "${i + 1}. ${pet.getString("name")} - ${pet.getInt("voteCount")} votes"; textSize = 22f }
                val image = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, (160 * resources.displayMetrics.density).toInt())
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                Picasso.get().load(Api.BASE_URL + pet.getString("imageUrl")).fit().centerInside().into(image)
                petList.addView(title); petList.addView(image)
            }
        }
    }
}
