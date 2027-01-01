package org.json

class JSONException(message: String? = null) : Exception(message)

class JSONObject {
    private val map = LinkedHashMap<String, Any?>()

    constructor()
    constructor(json: String) { parse(json.trim()).let { if (it is JSONObject) map.putAll(it.map) else throw JSONException("Not an object") } }
    constructor(map: Map<*, *>) { map.forEach { (k, v) -> this.map[k.toString()] = wrap(v) } }

    /** Null takes the key out, as in org.json; JSON's own null is [NULL]. */
    fun put(key: String, value: Any?): JSONObject { if (value == null) map.remove(key) else map[key] = wrap(value); return this }
    fun putOpt(key: String, value: Any?): JSONObject { if (value != null) put(key, value); return this }
    fun remove(key: String): Any? = map.remove(key)
    fun has(key: String) = map.containsKey(key)
    fun isNull(key: String) = !map.containsKey(key) || map[key] == null || map[key] === NULL
    fun length() = map.size
    fun keys(): Iterator<String> = map.keys.iterator()
    fun names(): JSONArray? = if (map.isEmpty()) null else JSONArray(map.keys.toList())

    fun get(key: String): Any = map[key] ?: throw JSONException("Missing $key")
    fun opt(key: String): Any? = map[key]?.takeUnless { it === NULL }
    fun getString(key: String) = if (isNull(key)) throw JSONException("Missing $key") else optString(key)
    fun optString(key: String, fallback: String = ""): String {
        val v = opt(key) ?: return fallback
        return v.toString()
    }
    fun getInt(key: String) = optInt(key).also { if (!has(key) || isNull(key)) throw JSONException("Missing $key") }
    fun optInt(key: String, fallback: Int = 0) = when (val v = opt(key)) {
        is Number -> v.toInt()
        is String -> v.toIntOrNull() ?: fallback
        is Boolean -> if (v) 1 else 0
        else -> fallback
    }
    fun getLong(key: String) = optLong(key).also { if (!has(key) || isNull(key)) throw JSONException("Missing $key") }
    fun optLong(key: String, fallback: Long = 0) = when (val v = opt(key)) {
        is Number -> v.toLong()
        is String -> v.toLongOrNull() ?: fallback
        else -> fallback
    }
    fun getDouble(key: String) = optDouble(key).also { if (it.isNaN()) throw JSONException("Missing $key") }
    fun optDouble(key: String, fallback: Double = Double.NaN) = when (val v = opt(key)) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull() ?: fallback
        else -> fallback
    }
    fun getBoolean(key: String) = optBoolean(key).also { if (isNull(key)) throw JSONException("Missing $key") }
    fun optBoolean(key: String, fallback: Boolean = false) = when (val v = opt(key)) {
        is Boolean -> v
        is String -> v.equals("true", true)
        is Number -> v.toInt() != 0
        else -> fallback
    }
    fun getJSONObject(key: String) = optJSONObject(key) ?: throw JSONException("Missing object $key")
    fun optJSONObject(key: String) = opt(key) as? JSONObject
    fun getJSONArray(key: String) = optJSONArray(key) ?: throw JSONException("Missing array $key")
    fun optJSONArray(key: String) = opt(key) as? JSONArray
    fun toMap(): Map<String, Any?> = map

    override fun toString(): String = buildString { write(this) }
    fun toString(indent: Int): String = toString()
    internal fun write(out: StringBuilder) {
        out.append('{')
        var first = true
        for ((k, v) in map) {
            if (!first) out.append(',')
            first = false
            quote(k, out)
            out.append(':')
            writeValue(v, out)
        }
        out.append('}')
    }

    companion object {
        val NULL: Any = object { override fun toString() = "null" }
        fun quote(text: String) = StringBuilder().also { quote(text, it) }.toString()
        fun numberToString(n: Number) = n.toString()
    }
}

class JSONArray {
    private val list = ArrayList<Any?>()
    constructor()
    constructor(json: String) { parse(json.trim()).let { if (it is JSONArray) list.addAll(it.list) else throw JSONException("Not an array") } }
    constructor(values: Collection<*>) { values.forEach { list += wrap(it) } }

    fun put(value: Any?): JSONArray { list += wrap(value); return this }
    fun length() = list.size
    fun get(i: Int) = list[i] ?: throw JSONException("Missing $i")
    fun opt(i: Int) = list.getOrNull(i)?.takeUnless { it === JSONObject.NULL }
    fun optString(i: Int, fallback: String = "") = opt(i)?.toString() ?: fallback
    fun getString(i: Int) = opt(i)?.toString() ?: throw JSONException("Missing $i")
    fun optInt(i: Int, fallback: Int = 0) = (opt(i) as? Number)?.toInt() ?: optString(i).toIntOrNull() ?: fallback
    fun optLong(i: Int, fallback: Long = 0) = (opt(i) as? Number)?.toLong() ?: optString(i).toLongOrNull() ?: fallback
    fun optJSONObject(i: Int) = opt(i) as? JSONObject
    fun getJSONObject(i: Int) = optJSONObject(i) ?: throw JSONException("Missing object $i")
    fun optJSONArray(i: Int) = opt(i) as? JSONArray
    fun remove(i: Int): Any? = if (i in list.indices) list.removeAt(i) else null
    override fun toString(): String = buildString { write(this) }
    internal fun write(out: StringBuilder) {
        out.append('[')
        list.forEachIndexed { i, v ->
            if (i > 0) out.append(',')
            writeValue(v, out)
        }
        out.append(']')
    }
}

private fun wrap(value: Any?): Any? = when (value) {
    null, JSONObject.NULL -> JSONObject.NULL
    is JSONObject, is JSONArray, is String, is Boolean, is Number -> value
    is Map<*, *> -> JSONObject(value)
    is Collection<*> -> JSONArray(value)
    else -> value.toString()
}

private fun writeValue(value: Any?, out: StringBuilder) {
    when (value) {
        null, JSONObject.NULL -> out.append("null")
        is JSONObject -> value.write(out)
        is JSONArray -> value.write(out)
        is String -> quote(value, out)
        is Boolean, is Number -> out.append(value.toString())
        else -> quote(value.toString(), out)
    }
}

private fun quote(text: String, out: StringBuilder) {
    out.append('"')
    for (c in text) when (c) {
        '"' -> out.append("\\\"")
        '\\' -> out.append("\\\\")
        '\n' -> out.append("\\n")
        '\r' -> out.append("\\r")
        '\t' -> out.append("\\t")
        else -> if (c.code < 0x20) out.append("\\u" + c.code.toString(16).padStart(4, '0')) else out.append(c)
    }
    out.append('"')
}

private fun parse(text: String): Any? {
    val p = Parser(text)
    val value = p.value()
    p.skip()
    return value
}

private class Parser(val text: String) {
    var i = 0
    fun skip() { while (i < text.length && text[i].isWhitespace()) i++ }
    fun value(): Any? {
        skip()
        if (i >= text.length) throw JSONException("Empty JSON")
        return when (text[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> string()
            't' -> { expect("true"); true }
            'f' -> { expect("false"); false }
            'n' -> { expect("null"); JSONObject.NULL }
            else -> number()
        }
    }
    fun obj(): JSONObject {
        i++
        val o = JSONObject()
        skip()
        if (i < text.length && text[i] == '}') { i++; return o }
        while (true) {
            skip()
            val key = string()
            skip()
            if (i >= text.length || text[i] != ':') throw JSONException("Expected :")
            i++
            o.put(key, value())
            skip()
            when {
                i < text.length && text[i] == ',' -> i++
                i < text.length && text[i] == '}' -> { i++; return o }
                else -> throw JSONException("Expected }")
            }
        }
    }
    fun arr(): JSONArray {
        i++
        val a = JSONArray()
        skip()
        if (i < text.length && text[i] == ']') { i++; return a }
        while (true) {
            a.put(value())
            skip()
            when {
                i < text.length && text[i] == ',' -> i++
                i < text.length && text[i] == ']' -> { i++; return a }
                else -> throw JSONException("Expected ]")
            }
        }
    }
    fun string(): String {
        if (text[i] != '"') throw JSONException("Expected string")
        i++
        val out = StringBuilder()
        while (i < text.length) {
            val c = text[i++]
            when (c) {
                '"' -> return out.toString()
                '\\' -> {
                    if (i >= text.length) throw JSONException("Bad escape")
                    when (val e = text[i++]) {
                        '"', '\\', '/' -> out.append(e)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000c')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            val hex = text.substring(i, (i + 4).coerceAtMost(text.length))
                            i += 4
                            out.append(hex.toInt(16).toChar())
                        }
                        else -> out.append(e)
                    }
                }
                else -> out.append(c)
            }
        }
        throw JSONException("Unclosed string")
    }
    fun number(): Number {
        val start = i
        if (i < text.length && text[i] == '-') i++
        while (i < text.length && (text[i].isDigit() || text[i] in ".eE+-")) i++
        val raw = text.substring(start, i)
        return raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: throw JSONException("Bad number $raw")
    }
    fun expect(word: String) {
        if (!text.startsWith(word, i)) throw JSONException("Expected $word")
        i += word.length
    }
}
