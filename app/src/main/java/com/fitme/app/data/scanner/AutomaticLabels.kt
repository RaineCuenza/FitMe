package com.fitme.app.data.scanner

/** Fashionpedia val2020 calibration and held-out verification. See tools/scanner/MODEL.md. */
internal object AutomaticLabels {
    val thresholds = mapOf(10 to .90f)
    val reviewFloors = mapOf(1 to .45f, 4 to .45f, 6 to .45f, 7 to .45f, 8 to .45f, 9 to .45f,
        10 to .45f, 13 to .55f, 14 to .55f, 21 to .65f, 23 to .70f, 24 to .65f)
}
