package com.example.shell

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

object SafeMathEvaluator {
    fun evaluate(expression: String): Result<Double> = runCatching {
        val clean = expression.trim()
        require(clean.isNotEmpty() && clean.length <= 200) { "Expresión vacía o demasiado larga." }
        val parser = Parser(clean)
        val value = parser.parseExpression()
        parser.skipSpaces()
        require(parser.isAtEnd()) { "Carácter inesperado en posición ${parser.pos + 1}." }
        require(value.isFinite()) { "El resultado no es finito." }
        value
    }

    private class Parser(private val src: String) {
        var pos = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipSpaces() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun consume(expected: Char): Boolean {
            skipSpaces()
            if (pos < src.length && src[pos] == expected) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                when {
                    consume('+') -> left += parseTerm()
                    consume('-') -> left -= parseTerm()
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Double {
            var left = parsePower()
            while (true) {
                when {
                    consume('*') -> left *= parsePower()
                    consume('/') -> {
                        val right = parsePower()
                        require(right != 0.0) { "División entre cero." }
                        left /= right
                    }
                    consume('%') -> {
                        val right = parsePower()
                        require(right != 0.0) { "Módulo entre cero." }
                        left %= right
                    }
                    else -> return left
                }
            }
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            return if (consume('^')) {
                val exp = parsePower()
                base.pow(exp)
            } else {
                base
            }
        }

        private fun parseUnary(): Double = when {
            consume('+') -> parseUnary()
            consume('-') -> -parseUnary()
            else -> parsePrimary()
        }

        private fun parsePrimary(): Double {
            skipSpaces()
            if (consume('(')) {
                val inner = parseExpression()
                require(consume(')')) { "Falta paréntesis de cierre." }
                return inner
            }
            val start = pos
            if (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) {
                while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
                return src.substring(start, pos).toDoubleOrNull()
                    ?: throw IllegalArgumentException("Número inválido.")
            }
            if (pos < src.length && src[pos].isLetter()) {
                while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
                val name = src.substring(start, pos).lowercase()
                if (name == "pi") return Math.PI
                if (name == "e") return Math.E
                require(consume('(')) { "Se esperaba '(' después de '$name'." }
                val args = mutableListOf<Double>()
                if (!consume(')')) {
                    do {
                        args.add(parseExpression())
                    } while (consume(','))
                    require(consume(')')) { "Falta ')' en llamada a '$name'." }
                }
                return applyFunction(name, args)
            }
            throw IllegalArgumentException("Expresión matemática inválida cerca de '${src.drop(pos).take(12)}'.")
        }

        private fun applyFunction(name: String, args: List<Double>): Double = when (name) {
            "sqrt" -> { require(args.size == 1); sqrt(args[0]) }
            "abs" -> { require(args.size == 1); abs(args[0]) }
            "round" -> { require(args.size == 1); round(args[0]) }
            "floor" -> { require(args.size == 1); floor(args[0]) }
            "ceil" -> { require(args.size == 1); ceil(args[0]) }
            "sin" -> { require(args.size == 1); sin(Math.toRadians(args[0])) }
            "cos" -> { require(args.size == 1); cos(Math.toRadians(args[0])) }
            "min" -> { require(args.size >= 2); args.min() }
            "max" -> { require(args.size >= 2); args.max() }
            else -> throw IllegalArgumentException("Función desconocida: '$name'.")
        }
    }
}
