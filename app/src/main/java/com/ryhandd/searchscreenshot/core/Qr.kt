package com.ryhandd.searchscreenshot.core

/** What a QR code is about. [name] goes with it where there is one: the network, or the shop. [value] is what is worth copying. */
data class QrContent(val what: What, val value: String, val name: String = "") {

    enum class What { LINK, WIFI, PAYMENT, TEXT }

    companion object {
        private val LINK = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

        fun of(text: String): QrContent {
            val plain = text.trim()
            return when {
                LINK.matches(plain) -> QrContent(What.LINK, plain)
                plain.startsWith("WIFI:", ignoreCase = true) -> wifi(plain) ?: QrContent(What.TEXT, plain)
                plain.startsWith("0002") -> payment(plain) ?: QrContent(What.TEXT, plain)
                else -> QrContent(What.TEXT, plain)
            }
        }

        /** "WIFI:T:WPA;S:Kos Lantai 2;P:rahasia;;", where a backslash protects the characters that mean something. */
        private fun wifi(text: String): QrContent? {
            val fields = HashMap<Char, String>()
            val part = StringBuilder()
            var i = 5
            while (i < text.length) {
                when (val c = text[i]) {
                    '\\' -> if (i + 1 < text.length) part.append(text[++i])
                    ';' -> {
                        if (part.length >= 2 && part[1] == ':') fields[part[0].uppercaseChar()] = part.substring(2)
                        part.clear()
                    }
                    else -> part.append(c)
                }
                i++
            }
            val name = fields['S']?.takeIf { it.isNotEmpty() } ?: return null
            return QrContent(What.WIFI, fields['P'].orEmpty().ifEmpty { name }, name)
        }

        /** QRIS: a row of fields, each with two digits for what it is and two for how long. Number 59 is the shop. */
        private fun payment(text: String): QrContent? {
            var i = 0
            while (i + 4 <= text.length) {
                val length = text.substring(i + 2, i + 4).toIntOrNull() ?: return null
                val end = i + 4 + length
                if (length < 0 || end > text.length) return null
                val field = text.substring(i, i + 2)
                if (field == "59" && length > 0) return text.substring(i + 4, end).trim().let { QrContent(What.PAYMENT, it, it) }
                i = end
            }
            return null
        }
    }
}
