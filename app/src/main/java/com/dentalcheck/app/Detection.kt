package com.dentalcheck.app

data class Detection(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float,
    val seen: Int = 1,
    val compared: Int = 1
) {
    init { require(compared in 1..3 && seen in 1..compared) }
    val frequency: String? get() = if (compared > 1) "$seen из $compared" else null
}
