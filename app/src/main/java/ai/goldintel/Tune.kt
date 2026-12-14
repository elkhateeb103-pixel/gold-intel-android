package ai.goldintel

/** One place for every tunable number, so changing a target never means
 *  editing the engines. Percentages are of the entry price. */
object Tune {

    const val TP1_PCT = 0.005
    const val TP2_PCT = 0.010
    const val TP1_LABEL = "0.5%"
    const val TP2_LABEL = "1%"
    const val MIN_SCORE = 70
    const val STOP_ATR = 1.2
    const val SLIP_USD = 0.05

    fun tp1(entry: Double, buy: Boolean): Double =
        if (buy) entry * (1 + TP1_PCT) else entry * (1 - TP1_PCT)

    fun tp2(entry: Double, buy: Boolean): Double =
        if (buy) entry * (1 + TP2_PCT) else entry * (1 - TP2_PCT)
}
