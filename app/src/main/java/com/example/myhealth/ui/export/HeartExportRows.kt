package com.example.myhealth.ui.export

import android.os.Bundle
import com.example.myhealth.ui.heart.HeartParameterDto
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.heart.HeartDiaryRepository
import com.example.myhealth.ui.heart.HeartDiarySource
import com.example.myhealth.ui.charts.ChartDateRange
import com.google.gson.JsonObject
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.ArrayDeque
import java.util.function.BiConsumer
import retrofit2.Call

/** Reads a complete PDF snapshot under the account that opened the file picker. */
internal class HeartExportRows(snapshot: Bundle, private val progress: BiConsumer<Int, Int>) : ExportRows<HeartParameterDto> {
    private val owner = snapshot.getString("session") ?: throw IOException("Missing export owner")
    private val range = ChartDateRange(LocalDate.parse(snapshot.getString("from")), LocalDate.parse(snapshot.getString("to")), ZoneId.of(snapshot.getString("zone")))
    private val buffer = ArrayDeque<HeartDiarySource.Item>()
    private val ids = mutableSetOf<Int>()
    private var total = -1
    private var page = 0
    private var received = 0
    private var delivered = 0
    @Volatile private var cancelled = false
    @Volatile private var request: Call<JsonObject>? = null
    override fun prepare() = fetch()
    override fun size() = total
    override fun next(): HeartParameterDto {
        checkActive()
        if (delivered >= total) throw IOException("Unexpected end of export")
        if (buffer.isEmpty()) fetch()
        val item = buffer.removeFirst(); delivered++
        return HeartParameterDto().apply { id = item.id; arm = item.arm; heartbeat = item.heartbeat; systola = item.systola; diastola = item.diastola; datetime = item.datetime }
    }
    override fun verifyComplete() {
        checkActive()
        if (delivered != total || received != total || buffer.isNotEmpty()) throw IOException("Incomplete export")
    }
    override fun cancel() { cancelled = true; request?.cancel() }
    private fun checkActive() {
        if (cancelled || Thread.currentThread().isInterrupted || ApiClient.currentSessionId() != owner) throw IOException("Export cancelled")
    }
    private fun fetch() {
        checkActive()
        val call = ApiClient.getApiService().getHeartDiaryPage(range.datetimeFrom(), range.datetimeTo(), ++page, 100, SessionScope(owner))
        request = call
        checkActive()
        val response = call.execute()
        try {
            checkActive()
            if (!response.isSuccessful) throw IOException("Heart export HTTP ${response.code()}")
            val body = response.body() ?: throw IOException("Missing export page")
            val result = try { HeartDiaryRepository.decode(body, page, 100, range) }
                catch (error: HeartDiaryRepository.Failure) { throw IOException("Invalid export page", error) }
            if (total >= 0 && total != result.total || received.toLong() + result.items.size > result.total || result.items.isEmpty() && received < result.total) {
                throw IOException("Collection changed or is incomplete")
            }
            total = result.total
            result.items.forEach { if (!ids.add(it.id)) throw IOException("Duplicate heart id"); buffer.addLast(it) }
            received += result.items.size
            progress.accept(received, total)
        } finally { response.errorBody()?.close() }
    }
}
