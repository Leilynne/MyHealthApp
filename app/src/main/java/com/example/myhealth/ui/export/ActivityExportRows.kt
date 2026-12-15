package com.example.myhealth.ui.export

import android.content.Context
import android.os.Bundle
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.activity.ActivityDiaryPage
import retrofit2.Call
import java.io.IOException
import java.util.ArrayDeque
import java.util.function.BiConsumer

/** Reads every page, distinguishing manual and watch IDs, within the original account. */
internal class ActivityExportRows(
    context: Context, private val range: Bundle,
    private val progress: BiConsumer<Int, Int>
) : ExportRows<ActivityDiaryPage.Item> {
    private val preferences = context.getSharedPreferences("MyHealthPrefs", 0)
    private val owner = preferences.getString("health_session_id", null)
        ?: throw IOException("No active account")
    private val buffer = ArrayDeque<ActivityDiaryPage.Item>()
    private val ids = HashSet<String>()
    private var total = -1
    private var page = 0
    private var received = 0
    private var delivered = 0
    @Volatile private var cancelled = false
    @Volatile private var request: Call<ActivityDiaryPage>? = null

    override fun prepare() = fetch()
    override fun size() = total
    override fun next(): ActivityDiaryPage.Item {
        checkActive()
        if (delivered >= total) throw IOException("Unexpected end of export")
        if (buffer.isEmpty()) fetch()
        delivered++
        return buffer.removeFirst()
    }
    override fun verifyComplete() {
        checkActive()
        if (delivered != total || received != total || buffer.isNotEmpty())
            throw IOException("Incomplete export")
    }
    override fun cancel() {
        cancelled = true
        request?.cancel()
    }
    private fun checkActive() {
        if (cancelled || Thread.currentThread().isInterrupted ||
            preferences.getString("health_session_id", null) != owner)
            throw IOException("Export cancelled")
    }
    private fun fetch() {
        checkActive()
        val call = ApiClient.getApiService().getActivityDiary(range.getString("from"),
            range.getString("to"), range.getString("zone"), ++page, 100, SessionScope(owner))
        request = call
        checkActive()
        val response = call.execute()
        checkActive()
        val body = response.body()
        if (!response.isSuccessful || body == null) {
            response.errorBody()?.close()
            throw IOException("Activity export failed: HTTP ${response.code()}")
        }
        val members = body.member ?: throw IOException("Missing rows")
        if (body.totalItems < 0 || (total >= 0 && total != body.totalItems) ||
            body.page != page || body.itemsPerPage != 100 || members.size > 100 ||
            received.toLong() + members.size > body.totalItems ||
            (members.isEmpty() && received < body.totalItems))
            throw IOException("Activity collection changed or is incomplete")
        total = body.totalItems
        for (item in members) {
            if (item == null || item.id <= 0 || item.source !in setOf("manual", "watch") ||
                item.endMs <= item.startMs || item.durationSeconds <= 0 ||
                (item.source == "watch" && item.calories != null) ||
                !ids.add("${item.source}:${item.id}"))
                throw IOException("Invalid activity row")
            buffer.addLast(item)
        }
        received += members.size
        progress.accept(received, total)
    }
}
