package ai.goldintel

/**
 * The one formatting rule the diagnostic text uses: a value that could not be computed is
 * printed as a dash, never as zero and never left blank. Kept next to the other texts so every
 * card prints a missing value the same way.
 */
internal fun nz(v: Double): String = if (v.isNaN()) "—" else fmt(v)
