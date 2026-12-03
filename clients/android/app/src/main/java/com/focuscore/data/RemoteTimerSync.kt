package com.focuscore.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Small, dependency-free heartbeat against the Go sync server's `/timer`
 * endpoint. Every device posts its current snapshot and receives the
 * authoritative row, so a work session or break started on one device appears
 * on the others within a couple of seconds.
 */
object RemoteTimerSync {
    @Volatile private var inFlight = false

    suspend fun sync(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (inFlight) return@withContext false
        val (server, token) = TimerStore.syncSettings(context)
        if (server.isBlank() || token.isBlank()) return@withContext false

        inFlight = true
        try {
            val body = TimerStore.snapshot(context).toString()
            val connection = (URL(server.trimEnd('/') + "/timer").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 3000
                readTimeout = 3000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return@withContext false
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val remote = JSONObject(response)
            TimerStore.applyRemote(context, remote)
        } catch (_: Exception) {
            false
        } finally {
            inFlight = false
        }
    }
}
