package com.example.myhealth.ui.heart

import android.content.Context
import com.example.myhealth.network.ApiService
import com.example.myhealth.ui.charts.ChartDateRange
import java.time.DateTimeException
import java.util.function.Consumer
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

/** All pages share the range's captured zone. Cancelled results cannot replace a newer load. */
class HeartChartLoader(context: Context, private val api: ApiService) {
    private val context = context.applicationContext
    private var request: Call<HeartParameterListResponse>? = null
    private var generation = 0
    fun cancel() { generation++; request?.cancel(); request = null }
    fun load(range: ChartDateRange, success: Consumer<List<HeartParameterDto>>, failed: Runnable) {
        cancel()
        val token = context.getSharedPreferences("MyHealthPrefs", 0).getString("auth_token", null)
        if (token == null) { failed.run(); return }
        page(generation, "Bearer $token", range, 1, ArrayList(), success, failed)
    }
    private fun page(id: Int, auth: String, range: ChartDateRange, page: Int,
                     rows: ArrayList<HeartParameterDto>, success: Consumer<List<HeartParameterDto>>, failed: Runnable) {
        val call = api.getHeartParametersPage(auth, range.datetimeFrom(), range.datetimeTo(), page, 100)
        request = call
        call.enqueue(object : Callback<HeartParameterListResponse> {
            override fun onResponse(call: Call<HeartParameterListResponse>, response: Response<HeartParameterListResponse>) {
                if (id != generation) return
                val body = response.body()
                if (!response.isSuccessful || body?.member == null) { failed.run(); return }
                rows.addAll(body.member)
                if (rows.size < body.totalItems) {
                    if (body.member.isEmpty() || page >= 100) { failed.run(); return }
                    page(id, auth, range, page + 1, rows, success, failed)
                    return
                }
                try {
                    rows.removeAll { !range.contains(it.datetime) }
                    success.accept(rows)
                } catch (error: DateTimeException) { failed.run() }
                catch (error: IllegalArgumentException) { failed.run() }
            }
            override fun onFailure(call: Call<HeartParameterListResponse>, error: Throwable) {
                if (id == generation && !call.isCanceled) failed.run()
            }
        })
    }
}
