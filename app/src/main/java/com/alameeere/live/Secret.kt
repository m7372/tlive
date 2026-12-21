package com.alameeere.live

/** The page password is injected at build time from a GitHub secret, never stored in the repository. */
internal object Secret {
    fun password(): String {
        val data = BuildConfig.P_DATA
        val mask = BuildConfig.P_MASK
        if (data.isEmpty()) return ""
        val out = CharArray(data.size)
        for (i in data.indices) out[i] = (data[i] xor mask[i % mask.size]).toChar()
        return String(out)
    }
}
