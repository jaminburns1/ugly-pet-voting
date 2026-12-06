package com.example.uglypetvoting

import android.content.Context
import android.widget.Toast
import com.android.volley.*
import com.android.volley.toolbox.*
import org.json.JSONObject

object Api {
    const val BASE_URL = "http://10.0.2.2:3000"
    private var queue: RequestQueue? = null
    fun queue(context: Context): RequestQueue = queue ?: Volley.newRequestQueue(context.applicationContext).also { queue = it }
    fun token(context: Context) = context.getSharedPreferences("session", Context.MODE_PRIVATE).getString("token", "") ?: ""
    fun headers(context: Context) = hashMapOf("Authorization" to "Bearer ${token(context)}")
    fun error(context: Context, error: VolleyError) {
        val message = try { JSONObject(String(error.networkResponse.data)).getString("error") }
        catch (e: Exception) { "Unable to connect to server." }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
    fun request(context: Context, method: Int, path: String, body: JSONObject? = null,
                authenticated: Boolean = true, success: (JSONObject) -> Unit) {
        val request = object : JsonObjectRequest(method, BASE_URL + path, body,
            { success(it) }, { error(context, it) }) {
            override fun getHeaders(): MutableMap<String, String> = if (authenticated) headers(context) else hashMapOf()
        }
        request.setShouldCache(false)
        queue(context).add(request)
    }
}
