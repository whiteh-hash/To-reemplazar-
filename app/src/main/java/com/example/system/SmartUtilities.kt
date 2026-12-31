package com.example.system

import java.security.SecureRandom
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

enum class ConversionCategory(val label: String, val units: List<UnitSpec>) {
    LENGTH(
        label = "Longitud",
        units = listOf(
            UnitSpec("km", "Kilómetros", 1000.0),
            UnitSpec("m", "Metros", 1.0),
            UnitSpec("cm", "Centímetros", 0.01),
            UnitSpec("mi", "Millas", 1609.344),
            UnitSpec("ft", "Pies", 0.3048),
            UnitSpec("in", "Pulgadas", 0.0254)
        )
    ),
    WEIGHT(
        label = "Peso",
        units = listOf(
            UnitSpec("kg", "Kilogramos", 1.0),
            UnitSpec("g", "Gramos", 0.001),
            UnitSpec("lb", "Libras", 0.45359237),
            UnitSpec("oz", "Onzas", 0.028349523125)
        )
    ),
    TEMP(
        label = "Temp",
        units = listOf(
            UnitSpec("°C", "Celsius", 1.0),
            UnitSpec("°F", "Fahrenheit", 1.0),
            UnitSpec("K", "Kelvin", 1.0)
        )
    ),
    VOLUME(
        label = "Volumen",
        units = listOf(
            UnitSpec("L", "Litros", 1.0),
            UnitSpec("ml", "Mililitros", 0.001),
            UnitSpec("gal", "Galones US", 3.785411784)
        )
    ),
    DATA(
        label = "Datos",
        units = listOf(
            UnitSpec("MB", "Megabytes", 1.0),
            UnitSpec("GB", "Gigabytes", 1024.0),
            UnitSpec("TB", "Terabytes", 1024.0 * 1024.0),
            UnitSpec("KB", "Kilobytes", 1.0 / 1024.0)
        )
    )
}

data class UnitSpec(
    val symbol: String,
    val label: String,
    val toBaseFactor: Double
)

object SmartUtilities {
    private val secureRandom = SecureRandom()
    private val fmt = DecimalFormat("#,##0.####", DecimalFormatSymbols(Locale.US))

    private val percentOfRegex = Regex(
        """(\d+(?:[.,]\d+)?)\s*(?:%|por\s*ciento)\s+de\s+(\d+(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE
    )
    private val calcPrefixRegex = Regex(
        """^(?:calcula|calcular|cu[aá]nto\s+es|resuelve|eval[uú]a|mate)[:\s]+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val pureExprRegex = Regex("""^[0-9+\-*/%^().,\s]+$""")
    private val unitConvertRegex = Regex(
        """(?:convierte|convertir|pasa|cu[aá]nt[oa]s?\s+[a-záéíóú°]+\s+son)?\s*(-?\d+(?:[.,]\d+)?)\s*(°?\s*[a-zA-Z]+|grados?\s*[cfk]|kil[oó]metros?|metros?|cent[ií]metros?|millas?|pies?|pulgadas?|kilos?|kilogramos?|gramos?|libras?|onzas?|litros?|galones?|mililitros?|mb|gb|tb|kb)\s+(?:a|en)\s+(°?\s*[a-zA-Z]+|grados?\s*[cfk]|kil[oó]metros?|metros?|cent[ií]metros?|millas?|pies?|pulgadas?|kilos?|kilogramos?|gramos?|libras?|onzas?|litros?|galones?|mililitros?|mb|gb|tb|kb)""",
        RegexOption.IGNORE_CASE
    )
    private val diceRegex = Regex("""(?:dado|dados)\s*(?:de\s*(\d{1,4}))?""", RegexOption.IGNORE_CASE)
    private val randomRangeRegex = Regex(
        """(?:n[uú]mero\s+)?(?:aleatorio|random)\s+(?:entre\s+)?(\d{1,6})\s+(?:y|al|-)\s+(\d{1,6})""",
        RegexOption.IGNORE_CASE
    )
    private val chooseRegex = Regex("""^(?:elige|escoge|decide)\s+(?:entre\s+)?(.+)$""", RegexOption.IGNORE_CASE)
    private val passLenRegex = Regex("""(?:contrase[nñ]a|password|clave\s+segura)(?:.{0,18}?(\d{1,2}))?""", RegexOption.IGNORE_CASE)

    fun formatNumber(value: Double): String {
        if (!value.isFinite()) return "Error"
        val rounded = if (kotlin.math.abs(value - value.roundToLong()) < 1e-9 && kotlin.math.abs(value) < 1e14) {
            value.roundToLong().toString()
        } else {
            fmt.format(value)
        }
        return rounded
    }

    fun convert(value: Double, category: ConversionCategory, fromIdx: Int, toIdx: Int): Double {
        val from = category.units.getOrElse(fromIdx) { category.units.first() }
        val to = category.units.getOrElse(toIdx) { category.units.last() }
        if (from.symbol == to.symbol) return value
        return if (category == ConversionCategory.TEMP) {
            val celsius = when (from.symbol) {
                "°C" -> value
                "°F" -> (value - 32.0) * 5.0 / 9.0
                "K" -> value - 273.15
                else -> value
            }
            when (to.symbol) {
                "°C" -> celsius
                "°F" -> (celsius * 9.0 / 5.0) + 32.0
                "K" -> celsius + 273.15
                else -> celsius
            }
        } else {
            val base = value * from.toBaseFactor
            base / to.toBaseFactor
        }
    }

    fun generatePassword(length: Int = 16, includeSymbols: Boolean = true): String {
        val safeLen = length.coerceIn(8, 40)
        val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        val lower = "abcdefghijkmnopqrstuvwxyz"
        val digits = "23456789"
        val symbols = "!@#\$%&*-_+="
        val alphabet = if (includeSymbols) upper + lower + digits + symbols else upper + lower + digits
        val chars = CharArray(safeLen)
        chars[0] = upper[secureRandom.nextInt(upper.length)]
        chars[1] = lower[secureRandom.nextInt(lower.length)]
        chars[2] = digits[secureRandom.nextInt(digits.length)]
        val start = if (includeSymbols && safeLen >= 4) {
            chars[3] = symbols[secureRandom.nextInt(symbols.length)]
            4
        } else {
            3
        }
        for (i in start until safeLen) {
            chars[i] = alphabet[secureRandom.nextInt(alphabet.length)]
        }
        // Fisher-Yates shuffle
        for (i in safeLen - 1 downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    fun flipCoin(): String = if (secureRandom.nextBoolean()) "Cara" else "Cruz"

    fun rollDice(sides: Int = 6): Int {
        val safe = sides.coerceIn(2, 1000)
        return secureRandom.nextInt(safe) + 1
    }

    fun randomBetween(min: Int, max: Int): Int {
        val lo = minOf(min, max)
        val hi = maxOf(min, max)
        return lo + secureRandom.nextInt((hi - lo).coerceAtLeast(1) + 1)
    }

    fun tryHandleVoiceQuery(rawInput: String): String? {
        val original = rawInput.trim().trimEnd('?', '!', '.')
        val lower = original.lowercase(Locale.ROOT)

        // Date / day of week
        if (lower.contains("qué fecha") || lower.contains("que fecha") || lower.contains("día es hoy") || lower.contains("dia es hoy") || lower == "fecha") {
            val df = SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-419"))
            return "Hoy es ${df.format(Date())}, jefe."
        }

        // Coin flip
        if (lower.contains("lanza una moneda") || lower.contains("tira una moneda") || lower.contains("cara o cruz") || lower == "moneda") {
            return "Salió ${flipCoin()}, jefe."
        }

        // Dice
        if (lower.contains("tira un dado") || lower.contains("lanza un dado") || lower == "dado") {
            val sides = diceRegex.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 6
            val safeSides = sides.coerceIn(2, 1000)
            return "El dado de $safeSides caras marcó ${rollDice(safeSides)}, jefe."
        }

        // Random range
        randomRangeRegex.find(lower)?.let { m ->
            val a = m.groupValues[1].toIntOrNull() ?: return@let
            val b = m.groupValues[2].toIntOrNull() ?: return@let
            return "Número aleatorio entre ${minOf(a, b)} y ${maxOf(a, b)}: ${randomBetween(a, b)}, jefe."
        }

        // Decision picker: "elige entre pizza, tacos y sushi"
        chooseRegex.find(original)?.let { m ->
            val listRaw = m.groupValues[1]
            val options = listRaw
                .split(Regex("""\s*(?:,|\bo\b|\by\b)\s*""", RegexOption.IGNORE_CASE))
                .map { it.trim(' ', '.', '?', '!') }
                .filter { it.isNotBlank() }
            if (options.size >= 2) {
                val pick = options[secureRandom.nextInt(options.size)]
                return "Yo elijo: $pick, jefe."
            }
        }

        // Password generator
        if (lower.contains("genera") && (lower.contains("contraseña") || lower.contains("contrasena") || lower.contains("password") || lower.contains("clave segura")) ||
            lower.startsWith("contraseña de ") || lower.startsWith("contrasena de ")
        ) {
            val len = passLenRegex.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(8, 32) ?: 16
            val pwd = generatePassword(len, includeSymbols = true)
            return "Clave segura ($len caracteres): $pwd"
        }

        // Percentage shorthand: "25% de 800"
        percentOfRegex.find(lower)?.let { m ->
            val pct = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@let
            val total = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return@let
            val res = (pct / 100.0) * total
            return "${formatNumber(pct)}% de ${formatNumber(total)} es ${formatNumber(res)}, jefe."
        }

        // Unit conversion
        unitConvertRegex.find(lower)?.let { m ->
            val value = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@let
            val fromRaw = m.groupValues[2].trim()
            val toRaw = m.groupValues[3].trim()
            val resolved = resolveConversion(value, fromRaw, toRaw)
            if (resolved != null) return resolved
        }

        // Math expression (explicit prefix or pure arithmetic)
        val exprCandidate = calcPrefixRegex.find(original)?.groupValues?.getOrNull(1)?.trim()
            ?: if (pureExprRegex.matches(original) && original.any { it in "+-*/%^" } && original.any { it.isDigit() }) original else null
        if (exprCandidate != null) {
            val normalized = exprCandidate
                .replace("×", "*")
                .replace("÷", "/")
                .replace("x", "*", ignoreCase = true)
                .replace("raíz de ", "sqrt(", ignoreCase = true)
                .replace("raiz de ", "sqrt(", ignoreCase = true)
                .replace(',', '.')
            val closed = if (normalized.count { it == '(' } > normalized.count { it == ')' }) {
                normalized + ")".repeat(normalized.count { it == '(' } - normalized.count { it == ')' })
            } else normalized
            val evaluated = evaluateExpression(closed)
            if (evaluated != null && evaluated.isFinite()) {
                return "Resultado: ${formatNumber(evaluated)}, jefe."
            }
        }

        return null
    }

    private fun resolveConversion(value: Double, fromRaw: String, toRaw: String): String? {
        val fromSym = normalizeUnitAlias(fromRaw) ?: return null
        val toSym = normalizeUnitAlias(toRaw) ?: return null
        val cat = ConversionCategory.entries.firstOrNull { c ->
            c.units.any { it.symbol == fromSym } && c.units.any { it.symbol == toSym }
        } ?: return null
        val fromIdx = cat.units.indexOfFirst { it.symbol == fromSym }
        val toIdx = cat.units.indexOfFirst { it.symbol == toSym }
        val out = convert(value, cat, fromIdx, toIdx)
        return "${formatNumber(value)} $fromSym = ${formatNumber(out)} $toSym, jefe."
    }

    private fun normalizeUnitAlias(raw: String): String? {
        val clean = raw.lowercase(Locale.ROOT).replace(" ", "")
        return when {
            clean in setOf("km", "kilometro", "kilometros", "kilómetro", "kilómetros") -> "km"
            clean in setOf("m", "metro", "metros") -> "m"
            clean in setOf("cm", "centimetro", "centimetros", "centímetro", "centímetros") -> "cm"
            clean in setOf("mi", "milla", "millas") -> "mi"
            clean in setOf("ft", "pie", "pies") -> "ft"
            clean in setOf("in", "pulgada", "pulgadas") -> "in"
            clean in setOf("kg", "kilo", "kilos", "kilogramo", "kilogramos") -> "kg"
            clean in setOf("g", "gramo", "gramos") -> "g"
            clean in setOf("lb", "libra", "libras") -> "lb"
            clean in setOf("oz", "onza", "onzas") -> "oz"
            clean in setOf("c", "°c", "celsius", "gradosc", "gradoc") -> "°C"
            clean in setOf("f", "°f", "fahrenheit", "gradosf", "gradof") -> "°F"
            clean in setOf("k", "kelvin", "gradosk", "gradok") -> "K"
            clean in setOf("l", "litro", "litros") -> "L"
            clean in setOf("ml", "mililitro", "mililitros") -> "ml"
            clean in setOf("gal", "galon", "galones", "galón") -> "gal"
            clean == "mb" -> "MB"
            clean == "gb" -> "GB"
            clean == "tb" -> "TB"
            clean == "kb" -> "KB"
            else -> null
        }
    }

    fun evaluateExpression(expression: String): Double? {
        val clean = expression.replace(" ", "").lowercase(Locale.ROOT)
        if (clean.isEmpty()) return null
        return runCatching {
            val parser = SafeMathParser(clean)
            val result = parser.parse()
            if (parser.pos == clean.length && result.isFinite()) result else null
        }.getOrNull()
    }

    private class SafeMathParser(private val s: String) {
        var pos = 0

        fun parse(): Double = parseExpression()

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> return x
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; x *= parseFactor() }
                    '/' -> {
                        pos++
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("div0")
                        x /= d
                    }
                    '%' -> {
                        pos++
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("div0")
                        x %= d
                    }
                    else -> return x
                }
            }
            return x
        }

        private fun parseFactor(): Double {
            if (pos < s.length && s[pos] == '+') { pos++; return parseFactor() }
            if (pos < s.length && s[pos] == '-') { pos++; return -parseFactor() }
            var x = parsePrimary()
            while (pos < s.length && s[pos] == '^') {
                pos++
                x = x.pow(parseFactor())
            }
            return x
        }

        private fun parsePrimary(): Double {
            if (pos >= s.length) throw IllegalArgumentException("eof")
            if (s[pos] == '(') {
                pos++
                val v = parseExpression()
                if (pos < s.length && s[pos] == ')') pos++
                return v
            }
            if (s[pos].isDigit() || s[pos] == '.') {
                val start = pos
                while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                return s.substring(start, pos).toDouble()
            }
            if (s[pos].isLetter()) {
                val start = pos
                while (pos < s.length && s[pos].isLetter()) pos++
                val name = s.substring(start, pos)
                if (name == "pi") return PI
                if (name == "e") return Math.E
                val arg = parsePrimary()
                return when (name) {
                    "sqrt" -> sqrt(arg)
                    "sin" -> sin(Math.toRadians(arg))
                    "cos" -> cos(Math.toRadians(arg))
                    else -> throw IllegalArgumentException("fn")
                }
            }
            throw IllegalArgumentException("tok")
        }
    }
}
