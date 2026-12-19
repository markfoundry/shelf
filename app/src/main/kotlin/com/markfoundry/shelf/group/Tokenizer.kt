package com.markfoundry.shelf.group

/** Splits labels and package names into lower-case words for the keyword layer. */
object Tokenizer {
    /** Package parts that say nothing about what an app does. */
    val PACKAGE_STOP_WORDS = setOf(
        "com", "org", "net", "in", "co", "io", "app", "apps", "android", "mobile", "google", "samsung", "sec", "microsoft",
    )

    /** Splits on anything that is not a letter, combining mark or digit, and on camelCase boundaries. */
    fun label(text: String): List<String> {
        val out = ArrayList<String>()
        for (chunk in text.split(Regex("[^\\p{L}\\p{M}\\p{N}]+"))) {
            if (chunk.isEmpty()) continue
            splitCamel(chunk, out)
        }
        return out
    }

    /** Splits on '.' and '_' (and camelCase inside a part), drops stop words. */
    fun packageName(pkg: String): List<String> {
        val out = ArrayList<String>()
        for (part in pkg.split('.', '_')) {
            if (part.isEmpty()) continue
            val words = ArrayList<String>()
            splitCamel(part, words)
            for (w in words) if (w !in PACKAGE_STOP_WORDS) out.add(w)
        }
        return out
    }

    private fun splitCamel(chunk: String, out: MutableList<String>) {
        val sb = StringBuilder()
        for (i in chunk.indices) {
            val c = chunk[i]
            if (sb.isNotEmpty() && isBoundary(chunk, i)) {
                out.add(sb.toString().lowercase())
                sb.setLength(0)
            }
            sb.append(c)
        }
        if (sb.isNotEmpty()) out.add(sb.toString().lowercase())
    }

    // "myBank" -> my|Bank, "PDFReader" -> PDF|Reader, "Paytm2" stays "paytm2" (digits keep with letters).
    private fun isBoundary(s: String, i: Int): Boolean {
        val c = s[i]
        val p = s[i - 1]
        if (c.isUpperCase() && p.isLowerCase()) return true
        if (c.isUpperCase() && p.isUpperCase() && i + 1 < s.length && s[i + 1].isLowerCase()) return true
        return false
    }
}
