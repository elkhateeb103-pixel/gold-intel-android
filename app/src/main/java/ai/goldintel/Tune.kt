package ai.goldintel

object Tune {

    const val TP1_PCT = 0.0025
    const val TP2_PCT = 0.0050
    const val TP3_PCT = 0.0100
    const val TP1_LABEL = "0.25%"
    const val TP2_LABEL = "0.5%"
    const val TP3_LABEL = "1%"
    const val MIN_SCORE = 55
    const val STOP_ATR = 1.2
    const val SLIP_USD = 0.05

    fun tp1(entry: Double, buy: Boolean): Double =
        if (buy) entry * (1 + TP1_PCT) else entry * (1 - TP1_PCT)

    fun tp2(entry: Double, buy: Boolean): Double =
        if (buy) entry * (1 + TP2_PCT) else entry * (1 - TP2_PCT)

    fun tp3(entry: Double, buy: Boolean): Double =
        if (buy) entry * (1 + TP3_PCT) else entry * (1 - TP3_PCT)
}
