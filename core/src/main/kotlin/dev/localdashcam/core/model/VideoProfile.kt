package dev.localdashcam.core.model

enum class Resolution(val label: String, val width: Int, val height: Int) {
    HD("720p", 1280, 720),
    FHD("1080p", 1920, 1080),
    UHD("4K", 3840, 2160),
}

enum class VideoCodec(val label: String) { H264("H.264"), H265("H.265") }

data class VideoProfile(val resolution: Resolution, val fps: Int) {
    val label: String get() = "${resolution.label}$fps"

    companion object {
        val UHD30 = VideoProfile(Resolution.UHD, 30)
        val FHD30 = VideoProfile(Resolution.FHD, 30)
        val FHD24 = VideoProfile(Resolution.FHD, 24)
        val HD24 = VideoProfile(Resolution.HD, 24)

        /** Escalera de calidad para la reducción térmica, de mayor a menor. */
        val THERMAL_LADDER = listOf(UHD30, FHD30, FHD24, HD24)
    }
}
