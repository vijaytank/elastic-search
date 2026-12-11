package app.elastic.esplugin.core

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode

/**
 * Translates Kibana Query Language (KQL) expressions into Elasticsearch Query DSL JSON.
 *
 * Supports:
 * - `field: value`, `field: "phrase"`, `field: prefix*`
 * - `field: *` (exists query)
 * - Comparisons: `field >= 100`, `field < 50`, `field > 0`, `field <= 10`
 * - Boolean operators: `AND`, `OR`, `NOT` (case-insensitive) and parentheses `( ... )`
 * - Free-text terms (`error` -> `multi_match` / `query_string`)
 */
@Suppress("CyclomaticComplexMethod", "NestedBlockDepth", "ReturnCount")
object KqlTranslator {

    private val mapper = ObjectMapper()

    fun toQueryDsl(kql: String): ObjectNode {
        val trimmed = kql.trim()
        if (trimmed.isEmpty()) {
            return mapper.createObjectNode().apply {
                set<JsonNode>("match_all", mapper.createObjectNode())
            }
        }
        val tokens = tokenize(trimmed)
        val parser = Parser(tokens)
        return parser.parseOr()
    }

    private enum class TokenType { WORD, OP, LPAREN, RPAREN, AND, OR, NOT }
    private data class Token(val type: TokenType, val value: String)

    private fun tokenize(input: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c.isWhitespace() -> i++
                c == '(' -> { tokens.add(Token(TokenType.LPAREN, "(")); i++ }
                c == ')' -> { tokens.add(Token(TokenType.RPAREN, ")")); i++ }
                c == ':' -> { tokens.add(Token(TokenType.OP, ":")); i++ }
                c == '>' || c == '<' -> {
                    val op = if (i + 1 < input.length && input[i + 1] == '=') {
                        i += 2; "${c}="
                    } else {
                        i++; c.toString()
                    }
                    tokens.add(Token(TokenType.OP, op))
                }
                c == '"' -> {
                    val sb = StringBuilder()
                    i++
                    while (i < input.length && input[i] != '"') {
                        if (input[i] == '\\' && i + 1 < input.length) {
                            sb.append(input[i + 1])
                            i += 2
                        } else {
                            sb.append(input[i])
                            i++
                        }
                    }
                    if (i < input.length) i++
                    tokens.add(Token(TokenType.WORD, sb.toString()))
                }
                else -> {
                    val sb = StringBuilder()
                    while (i < input.length && !input[i].isWhitespace() &&
                        input[i] !in charArrayOf('(', ')', ':', '>', '<')
                    ) {
                        sb.append(input[i])
                        i++
                    }
                    val word = sb.toString()
                    val type = when (word.uppercase()) {
                        "AND" -> TokenType.AND
                        "OR" -> TokenType.OR
                        "NOT" -> TokenType.NOT
                        else -> TokenType.WORD
                    }
                    tokens.add(Token(type, word))
                }
            }
        }
        return tokens
    }

    private class Parser(private val tokens: List<Token>) {
        private var pos = 0

        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun next(): Token = tokens[pos++]

        fun parseOr(): ObjectNode {
            val items = mutableListOf(parseAnd())
            while (peek()?.type == TokenType.OR) {
                next()
                items.add(parseAnd())
            }
            return if (items.size == 1) items[0] else boolShould(items)
        }

        private fun parseAnd(): ObjectNode {
            val items = mutableListOf(parseNot())
            while (peek() != null && peek()!!.type != TokenType.OR && peek()!!.type != TokenType.RPAREN) {
                if (peek()?.type == TokenType.AND) next()
                items.add(parseNot())
            }
            return if (items.size == 1) items[0] else boolMust(items)
        }

        private fun parseNot(): ObjectNode {
            if (peek()?.type == TokenType.NOT) {
                next()
                val inner = parsePrimary()
                return mapper.createObjectNode().apply {
                    set<JsonNode>("bool", mapper.createObjectNode().apply {
                        set<JsonNode>("must_not", mapper.createArrayNode().add(inner))
                    })
                }
            }
            return parsePrimary()
        }

        private fun parsePrimary(): ObjectNode {
            val tok = peek() ?: return mapper.createObjectNode().apply {
                set<JsonNode>("match_all", mapper.createObjectNode())
            }
            if (tok.type == TokenType.LPAREN) {
                next()
                val expr = parseOr()
                if (peek()?.type == TokenType.RPAREN) next()
                return expr
            }
            if (tok.type == TokenType.WORD) {
                val fieldOrTerm = next().value
                val op = peek()
                if (op != null && op.type == TokenType.OP) {
                    next()
                    val valTok = peek()
                    if (valTok?.type == TokenType.LPAREN) {
                        next()
                        val groupExpr = parseFieldGroup(fieldOrTerm)
                        if (peek()?.type == TokenType.RPAREN) next()
                        return groupExpr
                    }
                    val value = if (valTok != null) next().value else "*"
                    return buildFieldClause(fieldOrTerm, op.value, value)
                }
                return mapper.createObjectNode().apply {
                    set<JsonNode>("query_string", mapper.createObjectNode().apply {
                        put("query", fieldOrTerm)
                    })
                }
            }
            next()
            return mapper.createObjectNode().apply {
                set<JsonNode>("match_all", mapper.createObjectNode())
            }
        }

        private fun parseFieldGroup(field: String): ObjectNode {
            val clauses = mutableListOf<ObjectNode>()
            while (peek() != null && peek()!!.type != TokenType.RPAREN) {
                val t = next()
                if (t.type == TokenType.OR || t.type == TokenType.AND) continue
                clauses.add(buildFieldClause(field, ":", t.value))
            }
            return if (clauses.size == 1) clauses[0] else boolShould(clauses)
        }

        private fun buildFieldClause(field: String, op: String, value: String): ObjectNode {
            if (op == ":" && value == "*") {
                return mapper.createObjectNode().apply {
                    set<JsonNode>("exists", mapper.createObjectNode().apply { put("field", field) })
                }
            }
            if (op in listOf(">", ">=", "<", "<=")) {
                val rangeOp = when (op) {
                    ">" -> "gt"
                    ">=" -> "gte"
                    "<" -> "lt"
                    else -> "lte"
                }
                val numVal = value.toDoubleOrNull()
                return mapper.createObjectNode().apply {
                    set<JsonNode>("range", mapper.createObjectNode().apply {
                        set<JsonNode>(field, mapper.createObjectNode().apply {
                            if (numVal != null) put(rangeOp, numVal) else put(rangeOp, value)
                        })
                    })
                }
            }
            if (value.contains("*") || value.contains("?")) {
                return mapper.createObjectNode().apply {
                    set<JsonNode>("wildcard", mapper.createObjectNode().apply {
                        put(field, value)
                    })
                }
            }
            return mapper.createObjectNode().apply {
                set<JsonNode>("match_phrase", mapper.createObjectNode().apply {
                    put(field, value)
                })
            }
        }

        private fun boolMust(items: List<ObjectNode>): ObjectNode {
            val arr: ArrayNode = mapper.createArrayNode()
            items.forEach { arr.add(it) }
            return mapper.createObjectNode().apply {
                set<JsonNode>("bool", mapper.createObjectNode().apply {
                    set<JsonNode>("must", arr)
                })
            }
        }

        private fun boolShould(items: List<ObjectNode>): ObjectNode {
            val arr: ArrayNode = mapper.createArrayNode()
            items.forEach { arr.add(it) }
            return mapper.createObjectNode().apply {
                set<JsonNode>("bool", mapper.createObjectNode().apply {
                    set<JsonNode>("should", arr)
                    put("minimum_should_match", 1)
                })
            }
        }
    }
}
