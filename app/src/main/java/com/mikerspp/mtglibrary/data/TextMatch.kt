package com.mikerspp.mtglibrary.data

fun similarity(a: String, b: String): Double {
    val x = a.lowercase()
    val y = b.lowercase()
    if (x == y) return 1.0
    if (x.isEmpty() || y.isEmpty()) return 0.0
    val d = IntArray(y.length + 1) { it }
    for (i in 1..x.length) {
        var prev = d[0]
        d[0] = i
        for (j in 1..y.length) {
            val tmp = d[j]
            d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (x[i - 1] == y[j - 1]) 0 else 1)
            prev = tmp
        }
    }
    return 1.0 - d[y.length].toDouble() / maxOf(x.length, y.length)
}
