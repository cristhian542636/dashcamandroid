package dev.localdashcam.ui.common

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {
    private val dateTime = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
    private val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun bytes(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024 * 1024)
        return if (gb >= 1) String.format(Locale.getDefault(), "%.1f GB", gb)
        else String.format(Locale.getDefault(), "%.0f MB", bytes / (1024.0 * 1024))
    }

    fun duration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
    }

    fun dateTime(ms: Long): String = dateTime.format(Date(ms))
    fun time(ms: Long): String = time.format(Date(ms))
}
