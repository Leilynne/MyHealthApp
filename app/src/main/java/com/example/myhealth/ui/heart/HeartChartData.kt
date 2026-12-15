package com.example.myhealth.ui.heart

import com.example.myhealth.time.ApiDateTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** Each measurement keeps its own slot, including simultaneous measurements. */
class HeartChartData private constructor() {
    class Point(@JvmField val x: Float, @JvmField val value: Int, @JvmField val measurement: HeartParameterDto)
    class Series(@JvmField val label: String, @JvmField val upper: Boolean, @JvmField val arm: String) {
        @JvmField val points = ArrayList<Point>()
    }
    @JvmField val labels = ArrayList<String>()
    @JvmField val series = ArrayList<Series>()
    companion object {
        @JvmStatic @JvmOverloads
        fun build(measurements: List<HeartParameterDto>, pressure: Boolean, singleDay: Boolean,
                  zone: ZoneId = ZoneId.systemDefault()): HeartChartData {
            val result = HeartChartData()
            val groups = linkedMapOf<String, Series>()
            measurements.sortedBy { timestamp(it.datetime) }.forEachIndexed { index, item ->
                result.labels.add(ApiDateTime.format(item.datetime, if (singleDay) "HH:mm" else "dd.MM HH:mm", zone))
                if (pressure) {
                    val arm = item.arm.takeIf { it == "left" || it == "right" } ?: "unknown"
                    val title = armLabel(arm)
                    val upper = groups.getOrPut("$arm:upper") { Series("$title · верхнее", true, arm) }
                    val lower = groups.getOrPut("$arm:lower") { Series("$title · нижнее", false, arm) }
                    upper.points.add(Point(index - 0.18f, item.systola, item))
                    lower.points.add(Point(index + 0.18f, item.diastola, item))
                } else {
                    val pulse = groups.getOrPut("pulse") { Series("ЧСС, уд/мин", false, "") }
                    pulse.points.add(Point(index.toFloat(), item.heartbeat, item))
                }
            }
            result.series.addAll(groups.values)
            return result
        }
        private fun timestamp(value: String?): Instant = try { ApiDateTime.parse(value) }
            catch (error: DateTimeParseException) { Instant.MAX }
        @JvmStatic fun armLabel(arm: String?): String = when (arm) {
            "left" -> "Левая"
            "right" -> "Правая"
            else -> "Рука не указана"
        }
    }
}
