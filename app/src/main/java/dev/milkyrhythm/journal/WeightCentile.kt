package dev.milkyrhythm.journal

internal enum class WeightCentile(val z: Double, val argb: Int) {
    P97(1.880793608, 0xFF87663A.toInt()),
    P85(1.036433389, 0xFF6D775E.toInt()),
    P50(0.0, 0xFF3E634E.toInt()),
    P15(-1.036433389, 0xFF6D775E.toInt()),
    P3(-1.880793608, 0xFF87663A.toInt()),
}
