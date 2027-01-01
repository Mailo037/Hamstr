package app.hamstr.ui

import app.hamstr.hamstrFormat

fun formatDuration(sec: Int): String = if (sec >= 3600) hamstrFormat("%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60) else hamstrFormat("%d:%02d", sec / 60, sec % 60)

fun formatBytes(b: Long): String = when {
    b >= 1L shl 30 -> hamstrFormat("%.1f GB", b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> hamstrFormat("%.0f MB", b / (1L shl 20).toDouble())
    b >= 1L shl 10 -> hamstrFormat("%.0f KB", b / 1024.0)
    else -> "$b B"
}
