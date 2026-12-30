package dev.taskutil.core.model

import kotlinx.serialization.json.JsonObject

enum class ErrorCode(val wireCode: String, val cliExitCode: Int) {
    AMBIGUOUS_ID("ambiguous-id", 2),
    USAGE_ERROR("usage-error", 64),
    ACKNOWLEDGE_REQUIRED("acknowledge-required", 64),
    CONFIRM_TITLE_MISMATCH("confirm-title-mismatch", 64),
    TASK_BLOCK_PROTECTED("task-block-protected", 64),
    INVALID_QUERY("invalid-query", 65),
    INVALID_VALUE("invalid-value", 65),
    ALREADY_EXISTS("already-exists", 65),
    LOSSY_CONVERSION("lossy-conversion", 65),
    NOT_FOUND("not-found", 66),
    IO_ERROR("io-error", 74),
    IF_HASH_MISMATCH("if-hash-mismatch", 75),
    DIGEST_CONFLICT("file-changed-since-read", 75),
    BLOCK_CHANGED("block-changed", 75),
    BLOCK_GONE("block-gone", 75),
    SETTINGS_QUARANTINED("settings-quarantined", 78),
    VAULT_NOT_FOUND("vault-not-found", 78)
}

class TaskUtilException(
    val code: ErrorCode,
    override val message: String,
    val hint: String? = null,
    val details: JsonObject? = null
) : RuntimeException(message)
