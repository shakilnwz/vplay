package com.snxz.vplay.model

enum class ViewMode(val label: String, val shortLabel: String) {
    VR180("180° Dome", "180°"),
    VR360("360° Sphere", "360°"),
    FLAT("Flat 2D", "Flat")
}

enum class SbsFormat(val label: String, val shortLabel: String) {
    HORIZONTAL("Horizontal (L/R)", "H"),
    VERTICAL("Vertical (T/B)", "V")
}

enum class PlayerMode(val label: String) {
    VR("VR Flatten"),
    PORTRAIT("Portrait")
}

enum class PortraitScaleMode(val label: String) {
    FIT_HEIGHT("Fit Height"),
    FIT_SCREEN("Fit Screen"),
    CENTER_FOCUS("Center Focus")
}

enum class OrientationLockMode(val label: String) {
    AUTO("Auto"),
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait")
}

data class PlayerSettings(
    val viewMode: ViewMode = ViewMode.VR180,
    val isSbs: Boolean = true,
    val sbsFormat: SbsFormat = SbsFormat.HORIZONTAL,
    val invertStereo: Boolean = false,
    val playerMode: PlayerMode = PlayerMode.VR,
    val playbackSpeed: Float = 1.0f,
    val showHiddenFiles: Boolean = false
)
