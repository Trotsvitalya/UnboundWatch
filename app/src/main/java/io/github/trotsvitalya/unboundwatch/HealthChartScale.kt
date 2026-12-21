package io.github.trotsvitalya.unboundwatch

internal const val DEFAULT_STEP_GOAL = 10_000
internal const val DEFAULT_CALORIE_GOAL = 500

internal data class HealthChartScale(
    val bottom: Int,
    val top: Int,
    val peak: Int,
    val average: Double,
) {
    val midpoint: Int
        get() = bottom + (top - bottom) / 2

    fun fraction(value: Double): Float =
        ((value - bottom) / (top - bottom)).coerceIn(0.0, 1.0).toFloat()
}

internal fun healthChartScale(
    values: List<Int?>,
    bars: Boolean,
    goal: Int? = null,
): HealthChartScale? {
    val recorded = values.filterNotNull()
    val peak = recorded.maxOrNull() ?: return null
    val bottom = if (bars) 0 else (recorded.min() - 5).coerceAtLeast(0)
    val top = (goal ?: peak).coerceAtLeast(bottom + 1)
    return HealthChartScale(bottom, top, peak, recorded.average())
}
