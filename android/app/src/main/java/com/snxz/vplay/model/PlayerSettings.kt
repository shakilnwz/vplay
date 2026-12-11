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

enum class DecoderMode(val label: String, val shortLabel: String) {
    AUTO("Auto (HW + SW Fallback)", "Auto"),
    HARDWARE("Hardware (HW)", "HW"),
    SOFTWARE("Software (SW)", "SW")
}

enum class SharpnessPreset(val label: String, val amount: Float) {
    OFF("Off", 0f),
    CRISP("Crisp", 0.35f),
    ULTRA("Ultra", 0.75f);

    companion object {
        fun fromAmount(value: Float): SharpnessPreset {
            return entries.minByOrNull { kotlin.math.abs(it.amount - value) } ?: CRISP
        }
    }
}

data class PlayerSettings(
    val viewMode: ViewMode = ViewMode.VR180,
    val isSbs: Boolean = true,
    val sbsFormat: SbsFormat = SbsFormat.HORIZONTAL,
    val invertStereo: Boolean = false,
    val playerMode: PlayerMode = PlayerMode.VR,
    val playbackSpeed: Float = 1.0f,
    val showHiddenFiles: Boolean = false,
    val decoderMode: DecoderMode = DecoderMode.AUTO,
    val sharpness: Float = SharpnessPreset.CRISP.amount,
    val vividColor: Boolean = false
)
