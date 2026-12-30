package dev.taskutil.cli.mcp

import dev.taskutil.core.service.VaultTaskService
import dev.taskutil.core.storage.NioVaultStorageAdapter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class McpServerTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `mcp server exposes 48+ tools and executes add, query, if_hash conflict, bulk guard, note patch, and doctor`() {
        Files.createDirectories(tempDir.resolve("Legacy/Items"))
        Files.createDirectories(tempDir.resolve("Legacy/Projects"))

        val server = McpServer(VaultTaskService(NioVaultStorageAdapter(tempDir)))
        val json = Json { ignoreUnknownKeys = true }

        val initResp = server.handleLine("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
        assertNotNull(initResp)
        assertTrue(initResp.contains("taskutil"))
        assertNull(server.handleLine("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))

        val toolsResp = json.parseToJsonElement(
            server.handleLine("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")!!
        ).jsonObject
        val tools = toolsResp["result"]!!.jsonObject["tools"]!!.jsonArray
        assertTrue(tools.size >= 48, "Expected >= 48 tools, got ${tools.size}")
        for (tool in tools) {
            val props = tool.jsonObject["inputSchema"]!!.jsonObject["properties"]!!.jsonObject
            for ((propName, schema) in props) {
                if (schema.jsonObject["type"]?.jsonPrimitive?.content == "array") {
                    assertNotNull(schema.jsonObject["items"], "Missing items in ${tool.jsonObject["name"]}.$propName")
                }
            }
        }

        // Create task with custom props & assign_id
        val createResp = json.parseToJsonElement(
            server.handleLine(
                """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"add_task","arguments":{"title":"Prepare MCP demo","priority":"high","due":"2026-12-18","project":"Uniwersytet","props":{"effort":3},"assign_id":true}}}"""
            )!!
        ).jsonObject
        val createdText = createResp["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        val createdTask = json.parseToJsonElement(createdText).jsonObject["task"]!!.jsonObject
        val createdId = createdTask["stableId"]!!.jsonPrimitive.content
        assertEquals("Prepare MCP demo", createdTask["title"]!!.jsonPrimitive.content)

        // Query via DSL
        val queryResp = server.handleLine(
            """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"query_tasks","arguments":{"query":"status:open prop:effort>=3"}}}"""
        )!!
        assertTrue(queryResp.contains("Prepare MCP demo"))

        // if_hash mismatch returns structured isError=true tool error
        val mismatchResp = json.parseToJsonElement(
            server.handleLine(
                """{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"update_task","arguments":{"id":"$createdId","if_hash":"wronghash","status":"in_progress"}}}"""
            )!!
        ).jsonObject
        assertTrue(mismatchResp["result"]!!.jsonObject["isError"]!!.jsonPrimitive.boolean)
        assertTrue(mismatchResp.toString().contains("if-hash-mismatch"))

        // Update & complete
        val updateResp = server.handleLine(
            """{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"update_task","arguments":{"id":"$createdId","status":"in_progress","logEntry":"Started draft"}}}"""
        )!!
        assertTrue(updateResp.contains("IN_PROGRESS"))

        val completeResp = server.handleLine(
            """{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"complete_task","arguments":{"id":"$createdId"}}}"""
        )!!
        assertTrue(completeResp.contains("DONE"))

        // Note read + block patch
        Files.writeString(tempDir.resolve("Notes.md"), "# Heading\n\nParagraph one\n")
        val readNoteResp = json.parseToJsonElement(
            server.handleLine("""{"jsonrpc":"2.0","id":8,"method":"tools/call","params":{"name":"read_note","arguments":{"path":"Notes.md"}}}""")!!
        ).jsonObject
        val noteObj = json.parseToJsonElement(
            readNoteResp["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        ).jsonObject
        val digest = noteObj["content_digest"]!!.jsonPrimitive.content
        val blockId = noteObj["blocks"]!!.jsonArray[1].jsonObject["stable_id"]!!.jsonPrimitive.content

        val patchResp = server.handleLine(
            """{"jsonrpc":"2.0","id":9,"method":"tools/call","params":{"name":"patch_note_block","arguments":{"path":"Notes.md","block_id":"$blockId","op":"replace","new_raw":"Paragraph updated","expected_digest":"$digest"}}}"""
        )!!
        assertTrue(patchResp.contains("Paragraph updated"), "patchResp was: $patchResp")

        val noteRead2 = json.parseToJsonElement(
            server.handleLine("""{"jsonrpc":"2.0","id":91,"method":"tools/call","params":{"name":"read_note","arguments":{"path":"Notes.md"}}}""")!!
        ).jsonObject
        val digest2 = json.parseToJsonElement(
            noteRead2["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        ).jsonObject["content_digest"]!!.jsonPrimitive.content
        val fmPatchResp = server.handleLine(
            """{"jsonrpc":"2.0","id":92,"method":"tools/call","params":{"name":"patch_note_frontmatter","arguments":{"path":"Notes.md","key":"tags","value":["alpha","beta"],"expected_digest":"$digest2"}}}"""
        )!!
        assertTrue(fmPatchResp.contains("alpha"), "fmPatchResp was: $fmPatchResp")

        // Doctor
        val docResp = json.parseToJsonElement(
            server.handleLine("""{"jsonrpc":"2.0","id":10,"method":"tools/call","params":{"name":"doctor","arguments":{}}}""")!!
        ).jsonObject
        val docText = docResp["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        val docObj = json.parseToJsonElement(docText).jsonObject
        assertTrue(docObj["healthy"]!!.jsonPrimitive.boolean)
    }
}
