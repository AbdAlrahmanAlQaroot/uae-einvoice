package io.github.uaeeinvoice

internal class XmlBuilder {
    private val out = StringBuilder()
    private var depth = 0

    fun declaration() {
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
    }

    fun open(name: String, attrs: List<Pair<String, String>> = emptyList()) {
        indent()
        out.append('<').append(name)
        attrs.forEach { (k, v) -> out.append(' ').append(k).append("=\"").append(escape(v, true)).append('"') }
        out.append(">\n")
        depth++
    }

    fun close(name: String) {
        depth--
        indent()
        out.append("</").append(name).append(">\n")
    }

    fun leaf(name: String, value: String, vararg attrs: Pair<String, String>) {
        indent()
        out.append('<').append(name)
        attrs.forEach { (k, v) -> out.append(' ').append(k).append("=\"").append(escape(v, true)).append('"') }
        out.append('>').append(escape(value, false)).append("</").append(name).append(">\n")
    }

    inline fun block(name: String, attrs: List<Pair<String, String>> = emptyList(), body: () -> Unit) {
        open(name, attrs)
        body()
        close(name)
    }

    override fun toString(): String = out.toString()

    private fun indent() {
        repeat(depth) { out.append("  ") }
    }

    private fun escape(s: String, attr: Boolean): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> if (attr) sb.append("&quot;") else sb.append(c)
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }
}
