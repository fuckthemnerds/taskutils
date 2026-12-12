package dev.taskforge.core.query

sealed class QueryExpr {
    data class And(val left: QueryExpr, val right: QueryExpr) : QueryExpr()
    data class Or(val left: QueryExpr, val right: QueryExpr) : QueryExpr()
    data class Not(val inner: QueryExpr) : QueryExpr()
    data class Predicate(val token: String, val rawValue: String) : QueryExpr()
}
