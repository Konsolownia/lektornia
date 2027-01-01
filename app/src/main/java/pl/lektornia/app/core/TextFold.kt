package pl.lektornia.app.core

import java.text.Normalizer

/**
 * Reduces text to lowercase ASCII so that OCR slips such as l/ł, e/ę or a different
 * quote style do not count as differences. One output char is always one byte.
 */
object TextFold {
    /** Stands for "some character we cannot represent". It never matches anything. */
    const val UNKNOWN: Char = '\u007f'

    fun fold(s: String): String {
        val out = StringBuilder(s.length)
        for (ch in s) {
            when {
                ch in 'A'..'Z' -> out.append(ch + 32)
                ch.isWhitespace() || ch == '\u00a0' -> space(out)
                ch.code < 32 -> Unit
                ch.code < 127 -> out.append(ch)
                else -> foldSpecial(ch, out)
            }
        }
        if (out.isNotEmpty() && out.last() == ' ') out.setLength(out.length - 1)
        return out.toString()
    }

    fun bytes(s: String): ByteArray = fold(s).toByteArray(Charsets.US_ASCII)

    private fun space(out: StringBuilder) {
        if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
    }

    private fun foldSpecial(ch: Char, out: StringBuilder) {
        when (ch) {
            'ą', 'Ą' -> out.append('a')
            'ć', 'Ć' -> out.append('c')
            'ę', 'Ę' -> out.append('e')
            'ł', 'Ł' -> out.append('l')
            'ń', 'Ń' -> out.append('n')
            'ó', 'Ó' -> out.append('o')
            'ś', 'Ś' -> out.append('s')
            'ź', 'Ź', 'ż', 'Ż' -> out.append('z')
            'ß' -> out.append("ss")
            '–', '—', '‑', '−' -> out.append('-')
            '„', '”', '“', '«', '»' -> out.append('"')
            '’', '‘', '´' -> out.append('\'')
            '…' -> out.append("...")
            '♪', '♫', '¿', '¡', '\u200b', '\u200c', '\u200d', '\ufeff' -> Unit
            else -> {
                val base = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)[0].lowercaseChar()
                out.append(if (base.code in 33..126) base else UNKNOWN)
            }
        }
    }
}
