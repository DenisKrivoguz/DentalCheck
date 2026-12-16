package com.dentalcheck.app

// The optional retake classifier is not distributed with the public source.
internal fun ImageScanResult.reviewZones(): List<Int> = emptyList()

internal fun reviewTitle(ids: List<Int>): String =
    if (ids.size == 1) "Снимите зону ${ids.first()} ещё раз"
    else "Снимите зоны ${ids.joinToString(", ")} ещё раз"
