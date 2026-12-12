package dev.taskforge.core.query

import dev.taskforge.core.model.ErrorCode
import dev.taskforge.core.model.TaskForgeException

object QueryParser {

    private sealed class LexToken {
        data object LParen : LexToken()
        data object RParen : LexToken()
        data object AndOp : LexToken()
        data object OrOp : LexToken()
        data object NotOp : LexToken()
        data class Term(val raw: String) : LexToken()
    }

    fun parse(input: String): QueryExpr? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val tokens = lex(trimmed)
        if (tokens.isEmpty()) return null
        val cursor = Cursor(tokens)
        val expr = parseOr(cursor)
        if (cursor.hasNext()) {
            throw TaskForgeException(
                ErrorCode.INVALID_QUERY,
                "Unexpected token '${cursor.peek()}' in query"
            )
        }
        return expr
    }

    private fun lex(input: String): List<LexToken> {
        val out = mutableListOf<LexToken>()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch.isWhitespace()) {
                i++
                continue
            }
            if (ch == '(') {
                out.add(LexToken.LParen)
                i++
                continue
            }
            if (ch == ')') {
                out.add(LexToken.RParen)
                i++
                continue
            }

            // Read a word/term, keeping quoted segments and balanced (...) inside a term intact
            val sb = StringBuilder()
            var inQuotes = false
            var termParenDepth = 0
            while (i < input.length) {
                val c = input[i]
                if (!inQuotes) {
                    if (c.isWhitespace()) break
                    if (c == ')' && termParenDepth == 0) break
                    if (c == '(') {
                        if (sb.isEmpty()) break
                        termParenDepth++
                    } else if (c == ')' && termParenDepth > 0) {
                        termParenDepth--
                    }
                }
                if (c == '\\' && inQuotes && i + 1 < input.length) {
                    sb.append(c)
                    sb.append(input[i + 1])
                    i += 2
                    continue
                }
                if (c == '"') {
                    inQuotes = !inQuotes
                }
                sb.append(c)
                i++
            }
            if (inQuotes) {
                throw TaskForgeException(ErrorCode.INVALID_QUERY, "Unterminated quoted string in query")
            }

            val word = sb.toString()
            when (word.uppercase()) {
                "AND" -> out.add(LexToken.AndOp)
                "OR" -> out.add(LexToken.OrOp)
                "NOT" -> out.add(LexToken.NotOp)
                else -> out.add(LexToken.Term(word))
            }
        }
        return out
    }

    private class Cursor(private val tokens: List<LexToken>) {
        private var pos = 0
        fun hasNext(): Boolean = pos < tokens.size
        fun peek(): LexToken? = tokens.getOrNull(pos)
        fun next(): LexToken = tokens[pos++]
    }

    private fun parseOr(c: Cursor): QueryExpr {
        var left = parseAnd(c)
        while (c.peek() is LexToken.OrOp) {
            c.next()
            val right = parseAnd(c)
            left = QueryExpr.Or(left, right)
        }
        return left
    }

    private fun parseAnd(c: Cursor): QueryExpr {
        var left = parseUnary(c)
        while (c.hasNext()) {
            val next = c.peek()
            if (next is LexToken.AndOp) {
                c.next()
                val right = parseUnary(c)
                left = QueryExpr.And(left, right)
            } else if (next is LexToken.NotOp || next is LexToken.LParen || next is LexToken.Term) {
                val right = parseUnary(c)
                left = QueryExpr.And(left, right)
            } else {
                break
            }
        }
        return left
    }

    private fun parseUnary(c: Cursor): QueryExpr {
        if (!c.hasNext()) {
            throw TaskForgeException(ErrorCode.INVALID_QUERY, "Unexpected end of query")
        }
        return when (val tok = c.peek()!!) {
            is LexToken.NotOp -> {
                c.next()
                QueryExpr.Not(parseUnary(c))
            }
            is LexToken.LParen -> {
                c.next()
                val inner = parseOr(c)
                if (c.peek() !is LexToken.RParen) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Missing closing ')' in query")
                }
                c.next()
                inner
            }
            is LexToken.Term -> {
                c.next()
                parseTerm(tok.raw)
            }
            else -> throw TaskForgeException(ErrorCode.INVALID_QUERY, "Unexpected token in query: $tok")
        }
    }

    private fun parseTerm(raw: String): QueryExpr.Predicate {
        val colonIdx = raw.indexOf(':')
        if (colonIdx <= 0) {
            throw TaskForgeException(
                ErrorCode.INVALID_QUERY,
                "Bare word '$raw' is not allowed; use text:\"$raw\"",
                hint = "Prefix free text with text: e.g. text:\"$raw\""
            )
        }
        val token = raw.substring(0, colonIdx).lowercase()
        val rawVal = raw.substring(colonIdx + 1)
        val unquoted = unquoteIfWrapped(rawVal)

        if (token.startsWith("note-") && token != "note-prop") {
            throw TaskForgeException(
                ErrorCode.USAGE_ERROR,
                "Unsupported note filter token '$token:' in task query",
                hint = "Only note-prop: is supported in task queries"
            )
        }
        if (token.startsWith("event-")) {
            throw TaskForgeException(
                ErrorCode.USAGE_ERROR,
                "Unsupported event filter token '$token:' in task query",
                hint = "Device calendar events are not part of task queries"
            )
        }
        if (token !in KNOWN_TOKENS) {
            throw TaskForgeException(
                ErrorCode.INVALID_QUERY,
                "Unknown query token '$token:'",
                hint = "See agents.md for supported query tokens"
            )
        }
        if (token == "file" && unquoted.contains('/')) {
            throw TaskForgeException(
                ErrorCode.INVALID_QUERY,
                "file: matches basename only and cannot contain '/' (got '$unquoted')",
                hint = "Use path: for vault-relative paths"
            )
        }

        // Validate value eagerly for strict grammar compliance
        QueryEvaluator.validatePredicate(token, unquoted)
        return QueryExpr.Predicate(token, unquoted)
    }

    private fun unquoteIfWrapped(raw: String): String {
        if (raw.length >= 2 && raw.startsWith('"') && raw.endsWith('"')) {
            return raw.substring(1, raw.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }
        return raw
    }

    val KNOWN_TOKENS = setOf(
        "status", "priority", "due", "overdue", "scheduled", "pending", "start",
        "created", "completed", "modified", "cancelled", "happens",
        "duetime", "scheduledtime", "starttime",
        "tag", "context", "project", "text", "desc", "file", "path",
        "recurring", "recurs", "recurrence-interval", "recurrence-basis",
        "recurrence-weekday", "recurrence-based-on-completion",
        "subtask", "has-subtasks", "parent-complete", "parent-open",
        "all-subtasks-complete", "any-subtask-open",
        "blocking", "has-dependents", "blocked", "has-deps",
        "daily-note", "oncompletion", "source", "prop", "note-prop",
        "id", "stable_id", "action-item", "meeting"
    )
}
