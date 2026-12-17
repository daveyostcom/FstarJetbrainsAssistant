package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.github.daveyostcom.fstarjetbrainsassistant.settings.FStarExecutableDetector
import com.github.daveyostcom.fstarjetbrainsassistant.ui.ProofStateParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * End-to-end stdio integration test launching the actual bundled `fstar-vscode-assistant`
 * Node.js language server (`main.js`) with our `-r stdio-shim.js` preload shim and verifying:
 * 1. `stdio-shim.js` redirects `console.info(...)` away from stdout so LSP framing cannot corrupt.
 * 2. The bundled `main.js --stdio` completes a real LSP `initialize` -> `shutdown` -> `exit`
 *    lifecycle returning the exact capabilities expected by Rider/LSP4IJ.
 */
class FStarBundledServerIntegrationTest {

    @Test
    fun `stdio-shim prevents console_info from writing raw text to stdout`() {
        val node = FStarExecutableDetector.detectNodeExecutable()
        assumeNotNull("Node.js not installed in test environment", node)

        val shimPath = extractClasspathResource("fstar-lsp/stdio-shim.js")
        try {
            val process = ProcessBuilder(
                node!!,
                "-r",
                shimPath.toString(),
                "-e",
                "console.info('SHOULD_NOT_APPEAR_ON_STDOUT'); process.stdout.write('CLEAN_STDOUT');",
            ).start()

            val stdout = process.inputStream.readAllBytes().toString(StandardCharsets.UTF_8)
            val stderr = process.errorStream.readAllBytes().toString(StandardCharsets.UTF_8)
            assertTrue("Node shim process timed out", process.waitFor(10, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
            assertEquals("CLEAN_STDOUT", stdout)
            assertTrue("Expected console.info output redirected to stderr, got: $stderr", stderr.contains("SHOULD_NOT_APPEAR_ON_STDOUT"))
        } finally {
            Files.deleteIfExists(shimPath)
        }
    }

    @Test
    fun `bundled fstar-vscode-assistant server completes initialize and shutdown over stdio`() {
        val node = FStarExecutableDetector.detectNodeExecutable()
        assumeNotNull("Node.js not installed in test environment", node)

        val shimPath = extractClasspathResource("fstar-lsp/stdio-shim.js")
        val serverPath = extractClasspathResource("fstar-lsp/main.js")
        var process: Process? = null
        try {
            process = ProcessBuilder(node!!, "-r", shimPath.toString(), serverPath.toString(), "--stdio")
                .start()

            val out = process.outputStream
            val input = BufferedInputStream(process.inputStream)

            val initReq = """
                {
                  "jsonrpc": "2.0",
                  "id": 1,
                  "method": "initialize",
                  "params": {
                    "processId": null,
                    "rootUri": null,
                    "capabilities": {
                      "workspace": {
                        "configuration": true,
                        "workspaceFolders": true
                      }
                    },
                    "workspaceFolders": []
                  }
                }
            """.trimIndent()
            writeLspFrame(out, initReq)

            val initRespBody = readLspFrame(input)
            assertNotNull("Expected JSON-RPC initialize response from bundled F* LSP server", initRespBody)
            val initJson = JsonParser.parseString(initRespBody).asJsonObject
            assertEquals(1, initJson["id"].asInt)
            val capabilities = initJson["result"].asJsonObject["capabilities"].asJsonObject
            assertEquals(2, capabilities["textDocumentSync"].asInt)
            assertTrue(capabilities["hoverProvider"].asBoolean)
            assertTrue(capabilities["definitionProvider"].asBoolean)
            assertTrue(capabilities["documentRangeFormattingProvider"].asBoolean)
            assertTrue(capabilities["completionProvider"].asJsonObject["resolveProvider"].asBoolean)

            val shutdownReq = """{"jsonrpc":"2.0","id":2,"method":"shutdown","params":null}"""
            writeLspFrame(out, shutdownReq)
            val shutdownRespBody = readLspFrame(input)
            assertNotNull("Expected shutdown response", shutdownRespBody)
            assertEquals(2, JsonParser.parseString(shutdownRespBody).asJsonObject["id"].asInt)

            writeLspFrame(out, """{"jsonrpc":"2.0","method":"exit","params":null}""")
            assertTrue("Server did not exit cleanly after shutdown/exit", process.waitFor(10, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
        } finally {
            process?.destroyForcibly()
            Files.deleteIfExists(shimPath)
            Files.deleteIfExists(serverPath)
        }
    }

    @Test
    fun `bundled server serves Playground hover, verifies tactic proof state, and handles blank-line hover`() {
        val node = FStarExecutableDetector.detectNodeExecutable()
        val fstar = FStarExecutableDetector.detectFStarExecutable()
        assumeNotNull("Node.js not installed in test environment", node)
        assumeNotNull("fstar.exe not installed in test environment", fstar)

        val playgroundPath = Path.of("examples/Playground.fst").toAbsolutePath().normalize()
        assumeTrue("examples/Playground.fst not found", Files.isRegularFile(playgroundPath))
        val workspaceRoot = playgroundPath.parent.parent
        val docUri = playgroundPath.toUri().toString()
        val docText = Files.readString(playgroundPath, StandardCharsets.UTF_8)

        val shimPath = extractClasspathResource("fstar-lsp/stdio-shim.js")
        val serverPath = extractClasspathResource("fstar-lsp/main.js")
        var process: Process? = null
        try {
            val pb = ProcessBuilder(node!!, "-r", shimPath.toString(), serverPath.toString(), "--stdio")
                .directory(workspaceRoot.toFile())
            val env = pb.environment()
            val fstarDir = Path.of(fstar!!).toAbsolutePath().normalize().parent.toString()
            val nodeDir = Path.of(node).toAbsolutePath().normalize().parent.toString()
            val existingPath = env["PATH"].orEmpty()
            env["PATH"] = listOf(fstarDir, nodeDir, existingPath).filter { it.isNotBlank() }.joinToString(File.pathSeparator)
            process = pb.start()

            val out = process.outputStream
            val input = BufferedInputStream(process.inputStream)
            val incoming = LinkedBlockingQueue<String>()
            val eofMarker = "__EOF__"
            val readerThread = Thread {
                try {
                    while (true) {
                        val frame = readLspFrame(input) ?: break
                        incoming.put(frame)
                    }
                } catch (_: Exception) {
                } finally {
                    incoming.offer(eofMarker)
                }
            }.apply {
                isDaemon = true
                start()
            }

            fun nextMessage(timeoutMs: Long): JsonObject {
                val raw = incoming.poll(timeoutMs, TimeUnit.MILLISECONDS)
                    ?: throw AssertionError("Timed out after ${timeoutMs}ms waiting for LSP frame")
                if (raw == eofMarker) throw AssertionError("Unexpected EOF from bundled F* LSP server")
                return JsonParser.parseString(raw).asJsonObject
            }

            fun handleServerToClientRequest(msg: JsonObject) {
                val reqId = msg["id"] ?: return
                val method = msg["method"]?.asString ?: return
                val resultJson = if (method == "workspace/configuration") {
                    val count = msg["params"]?.asJsonObject?.getAsJsonArray("items")?.size() ?: 1
                    val cfg = FStarJsonCodec.gson.toJson(FStarServerSettings(flyCheck = true, debug = false))
                    "[" + List(count) { cfg }.joinToString(",") + "]"
                } else {
                    "null"
                }
                writeLspFrame(out, """{"jsonrpc":"2.0","id":$reqId,"result":$resultJson}""")
            }

            fun awaitResponse(
                expectedId: Int,
                timeoutMs: Long = 15_000L,
                onNotification: (JsonObject) -> Unit = {},
            ): JsonObject {
                val deadline = System.currentTimeMillis() + timeoutMs
                while (true) {
                    val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
                    val msg = nextMessage(remaining)
                    if (msg.has("method") && msg.has("id")) {
                        handleServerToClientRequest(msg)
                    } else if (msg.has("id") && msg["id"].isJsonPrimitive && msg["id"].asInt == expectedId) {
                        return msg
                    } else if (msg.has("method")) {
                        onNotification(msg)
                    }
                }
            }

            val rootUri = workspaceRoot.toUri().toString()
            val rootName = workspaceRoot.fileName?.toString() ?: "FstarJetbrainsAssistant"
            writeLspFrame(
                out,
                """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"processId":null,"rootUri":${FStarJsonCodec.gson.toJson(rootUri)},"capabilities":{"workspace":{"configuration":true,"workspaceFolders":true}},"workspaceFolders":[{"uri":${FStarJsonCodec.gson.toJson(rootUri)},"name":${FStarJsonCodec.gson.toJson(rootName)}}]}}""",
            )
            val initResp = awaitResponse(1)
            assertTrue(initResp["result"].asJsonObject["capabilities"].asJsonObject["hoverProvider"].asBoolean)

            writeLspFrame(out, """{"jsonrpc":"2.0","method":"initialized","params":{}}""")

            // Wait for and answer the server's initial workspace/configuration pull before opening documents
            var answeredConfig = false
            val configDeadline = System.currentTimeMillis() + 10_000L
            while (!answeredConfig && System.currentTimeMillis() < configDeadline) {
                val msg = nextMessage((configDeadline - System.currentTimeMillis()).coerceAtLeast(1L))
                if (msg.has("method") && msg.has("id")) {
                    handleServerToClientRequest(msg)
                    if (msg["method"].asString == "workspace/configuration") {
                        answeredConfig = true
                    }
                }
            }
            assertTrue("Expected server to request workspace/configuration after initialized", answeredConfig)

            writeLspFrame(
                out,
                """{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":${FStarJsonCodec.gson.toJson(docUri)},"languageId":"fstar","version":1,"text":${FStarJsonCodec.gson.toJson(docText)}}}}""",
            )

            // Wait for didOpen to create DocumentState and emit its initial $/fstar/status notification.
            // (Background flycheck intentionally emits empty fragments so it doesn't paint gutter markers,
            // while populating fstar_lax's symbol table; hover queues behind full-buffer automatically.)
            var documentOpened = false
            val openDeadline = System.currentTimeMillis() + 20_000L
            while (!documentOpened && System.currentTimeMillis() < openDeadline) {
                val msg = nextMessage((openDeadline - System.currentTimeMillis()).coerceAtLeast(1L))
                if (msg.has("method") && msg.has("id")) {
                    handleServerToClientRequest(msg)
                } else if (msg["method"]?.asString == "$/fstar/status") {
                    documentOpened = true
                }
            }
            assertTrue("Expected initial $/fstar/status after textDocument/didOpen", documentOpened)

            // 1. Hover on `append_length` (line 21, col 6) works via background flycheck (before full verify)
            writeLspFrame(
                out,
                """{"jsonrpc":"2.0","id":2,"method":"textDocument/hover","params":{"textDocument":{"uri":${FStarJsonCodec.gson.toJson(docUri)}},"position":{"line":21,"character":6}}}""",
            )
            val symbolHover = awaitResponse(2, timeoutMs = 20_000L)
            val symbolMd = symbolHover["result"].asJsonObject["contents"].asJsonObject["value"].asString
            assertTrue("Expected append_length symbol in hover, got: $symbolMd", symbolMd.contains("append_length"))
            assertTrue("Expected Lemma type in hover, got: $symbolMd", symbolMd.contains("Lemma"))

            // 2. Verify through tactic_demo (line 74) and wait for ok status covering tactic_demo
            writeLspFrame(
                out,
                """{"jsonrpc":"2.0","method":"$/fstar/verifyToPosition","params":{"uri":${FStarJsonCodec.gson.toJson(docUri)},"position":{"line":74,"character":0},"lax":false}}""",
            )
            var verifiedTacticDemo = false
            val verifyDeadline = System.currentTimeMillis() + 30_000L
            while (!verifiedTacticDemo && System.currentTimeMillis() < verifyDeadline) {
                val msg = nextMessage((verifyDeadline - System.currentTimeMillis()).coerceAtLeast(1L))
                if (msg.has("method") && msg.has("id")) {
                    handleServerToClientRequest(msg)
                } else if (msg["method"]?.asString == "$/fstar/status") {
                    val status = FStarJsonCodec.gson.fromJson(msg["params"], StatusNotificationParams::class.java)
                    verifiedTacticDemo = status.fragments.any {
                        it.statusKind == FStarStatusKind.OK && it.range.start.line <= 63 && it.range.end.line >= 72
                    }
                }
            }
            assertTrue("Expected Playground.fst tactic_demo to reach OK verification status", verifiedTacticDemo)

            // 3. Hover on `assert (x + y > 1) by (` (line 63, col 4) returns tactic proof state parsed by ProofStateParser
            writeLspFrame(
                out,
                """{"jsonrpc":"2.0","id":3,"method":"textDocument/hover","params":{"textDocument":{"uri":${FStarJsonCodec.gson.toJson(docUri)}},"position":{"line":63,"character":4}}}""",
            )
            val proofHover = awaitResponse(3)
            val proofMd = proofHover["result"].asJsonObject["contents"].asJsonObject["value"].asString
            val parsedProof = ProofStateParser.parse(proofMd)
            assertNotNull("Expected ProofStateParser to parse tactic hover markdown: $proofMd", parsedProof)
            assertEquals("single goal", parsedProof!!.label)
            assertEquals(1, parsedProof.goals.size)
            assertTrue(parsedProof.goals[0].targetType.contains("x + y > 1"))

            // 4. Edge case: hover on a blank line returns null result without error
            writeLspFrame(
                out,
                """{"jsonrpc":"2.0","id":4,"method":"textDocument/hover","params":{"textDocument":{"uri":${FStarJsonCodec.gson.toJson(docUri)}},"position":{"line":1,"character":0}}}""",
            )
            val blankHover = awaitResponse(4)
            assertTrue("Expected no JSON-RPC error on blank-line hover", !blankHover.has("error"))
            assertTrue("Expected null result on blank-line hover", !blankHover.has("result") || blankHover["result"].isJsonNull)

            // 5. Range formatting over a declaration returns a valid JSON-RPC TextEdit array without error
            writeLspFrame(
                out,
                """{"jsonrpc":"2.0","id":5,"method":"textDocument/rangeFormatting","params":{"textDocument":{"uri":${FStarJsonCodec.gson.toJson(docUri)}},"range":{"start":{"line":9,"character":0},"end":{"line":11,"character":0}},"options":{"tabSize":2,"insertSpaces":true}}}""",
            )
            val formatResp = awaitResponse(5, timeoutMs = 20_000L)
            assertTrue("Expected no JSON-RPC error on rangeFormatting, got: $formatResp", !formatResp.has("error"))
            assertTrue(
                "Expected array or null result from rangeFormatting, got: $formatResp",
                !formatResp.has("result") || formatResp["result"].isJsonNull || formatResp["result"].isJsonArray,
            )

            // 6. $/fstar/getFStarExe returns the resolved fstar executable for the open document
            writeLspFrame(
                out,
                """{"jsonrpc":"2.0","id":6,"method":"$/fstar/getFStarExe","params":{"uri":${FStarJsonCodec.gson.toJson(docUri)}}}""",
            )
            val fstarExeResp = awaitResponse(6, timeoutMs = 15_000L)
            assertTrue("Expected no JSON-RPC error on $/fstar/getFStarExe, got: $fstarExeResp", !fstarExeResp.has("error"))
            val parsedExe = FStarJsonCodec.gson.fromJson(fstarExeResp["result"], GetFStarExeResponse::class.java)
            assertNotNull("Expected non-null GetFStarExeResponse", parsedExe)
            assertTrue(
                "Expected non-blank fstar_exe from $/fstar/getFStarExe, got: ${parsedExe.fstarExe}",
                !parsedExe.fstarExe.isNullOrBlank(),
            )

            writeLspFrame(out, """{"jsonrpc":"2.0","method":"$/fstar/killAll","params":{}}""")
            writeLspFrame(out, """{"jsonrpc":"2.0","id":7,"method":"shutdown","params":null}""")
            awaitResponse(7)
            writeLspFrame(out, """{"jsonrpc":"2.0","method":"exit","params":null}""")
            assertTrue("Server did not exit cleanly after shutdown/exit", process.waitFor(10, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
            readerThread.interrupt()
        } finally {
            process?.toHandle()?.descendants()?.forEach { it.destroyForcibly() }
            process?.destroyForcibly()
            Files.deleteIfExists(shimPath)
            Files.deleteIfExists(serverPath)
        }
    }

    private fun extractClasspathResource(resourcePath: String): Path {
        val stream = javaClass.classLoader.getResourceAsStream(resourcePath)
            ?: throw AssertionError("Bundled resource missing from classpath: $resourcePath")
        val tmp = Files.createTempFile("fstar-test-", "-" + Path.of(resourcePath).fileName.toString())
        stream.use { Files.copy(it, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
        return tmp
    }

    private fun writeLspFrame(out: java.io.OutputStream, json: String) {
        val bytes = json.toByteArray(StandardCharsets.UTF_8)
        val header = "Content-Length: ${bytes.size}\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)
        out.write(header)
        out.write(bytes)
        out.flush()
    }

    private fun readLspFrame(input: BufferedInputStream): String? {
        var contentLength = -1
        while (true) {
            val line = readHeaderLine(input) ?: return null
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substringAfter(':').trim().toInt()
            }
        }
        if (contentLength <= 0) return null
        val payload = ByteArray(contentLength)
        var read = 0
        while (read < contentLength) {
            val n = input.read(payload, read, contentLength - read)
            if (n < 0) return null
            read += n
        }
        return String(payload, StandardCharsets.UTF_8)
    }

    private fun readHeaderLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString(StandardCharsets.US_ASCII)
            if (b == '\n'.code) {
                val raw = buf.toString(StandardCharsets.US_ASCII)
                return raw.removeSuffix("\r")
            }
            buf.write(b)
        }
    }
}
