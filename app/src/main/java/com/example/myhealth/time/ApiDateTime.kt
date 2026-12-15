package com.example.myhealth.time

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

object ApiDateTime {
    @JvmStatic fun parse(value: String?): Instant {
        val normalized = value.orEmpty().trim().replace(' ', 'T')
        return try { OffsetDateTime.parse(normalized).toInstant() }
        catch (error: DateTimeParseException) {
            // Legacy API omitted the offset but stored UTC.
            LocalDateTime.parse(normalized).toInstant(ZoneOffset.UTC)
        }
    }
    @JvmStatic @JvmOverloads
    fun format(value: String?, pattern: String, zone: ZoneId = ZoneId.systemDefault()): String =
        try { DateTimeFormatter.ofPattern(pattern, Locale.ROOT).withZone(zone).format(parse(value)) }
        catch (error: DateTimeParseException) { "—" }
}
