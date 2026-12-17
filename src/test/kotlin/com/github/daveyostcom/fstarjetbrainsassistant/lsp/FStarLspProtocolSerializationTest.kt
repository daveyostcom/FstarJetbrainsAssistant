package com.github.daveyostcom.fstarjetbrainsassistant.lsp

import com.google.gson.JsonParser
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.jsonrpc.json.MessageJsonHandler
import org.eclipse.lsp4j.jsonrpc.messages.NotificationMessage
import org.eclipse.lsp4j.jsonrpc.messages.RequestMessage
import org.eclipse.lsp4j.jsonrpc.services.ServiceEndpoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies exact JSON-RPC serialization/deserialization and LSP4J method binding
 * against real payloads extracted from `fstar-vscode-assistant/lspserver/src/`.
 */
class FStarLspProtocolSerializationTest {

    @Test
    fun `deserializes status notification covering all 7 fstar-vscode-assistant StatusKinds`() {
        val sampleJson = """
            {
              "uri": "file:///workspace/Example.fst",
              "fragments": [
                { "kind": "ok", "range": { "start": { "line": 0, "character": 0 }, "end": { "line": 4, "character": 12 } } },
                { "kind": "lax-ok", "range": { "start": { "line": 6, "character": 0 }, "end": { "line": 10, "character": 15 } } },
                { "kind": "light-ok", "range": { "start": { "line": 11, "character": 0 }, "end": { "line": 12, "character": 5 } } },
                { "kind": "in-progress", "range": { "start": { "line": 13, "character": 0 }, "end": { "line": 18, "character": 20 } } },
                { "kind": "failed", "range": { "start": { "line": 19, "character": 0 }, "end": { "line": 20, "character": 8 } } },
                { "kind": "light-failed", "range": { "start": { "line": 21, "character": 0 }, "end": { "line": 22, "character": 3 } } },
                { "kind": "started", "range": { "start": { "line": 22, "character": 3 }, "end": { "line": 30, "character": 0 } } }
              ]
            }
        """.trimIndent()

        val parsed = FStarJsonCodec.gson.fromJson(sampleJson, StatusNotificationParams::class.java)

        assertEquals("file:///workspace/Example.fst", parsed.uri)
        assertEquals(7, parsed.fragments.size)
        assertEquals(
            listOf(
                FStarStatusKind.OK,
                FStarStatusKind.LAX_OK,
                FStarStatusKind.LIGHT_OK,
                FStarStatusKind.IN_PROGRESS,
                FStarStatusKind.FAILED,
                FStarStatusKind.LIGHT_FAILED,
                FStarStatusKind.STARTED,
            ),
            parsed.fragments.map { it.statusKind },
        )
        assertEquals(Range(Position(0, 0), Position(4, 12)), parsed.fragments[0].range)
        assertEquals(Range(Position(22, 3), Position(30, 0)), parsed.fragments[6].range)
    }

    @Test
    fun `handles empty disposal status payload and unrecognized StatusKind safely`() {
        val emptyPayload = """{"uri":"file:///workspace/Example.fst","fragments":[]}"""
        val emptyParsed = FStarJsonCodec.gson.fromJson(emptyPayload, StatusNotificationParams::class.java)
        assertEquals("file:///workspace/Example.fst", emptyParsed.uri)
        assertTrue(emptyParsed.fragments.isEmpty())

        val unknownKindPayload = """
            {
              "uri": "file:///workspace/Example.fst",
              "fragments": [
                { "kind": "future-status-kind", "range": { "start": { "line": 1, "character": 0 }, "end": { "line": 2, "character": 0 } } }
              ]
            }
        """.trimIndent()
        val unknownParsed = FStarJsonCodec.gson.fromJson(unknownKindPayload, StatusNotificationParams::class.java)
        assertEquals(1, unknownParsed.fragments.size)
        assertEquals("future-status-kind", unknownParsed.fragments[0].kind)
        assertNull(unknownParsed.fragments[0].statusKind)
    }

    @Test
    fun `serializes verifyToPosition for full and lax verification with exact wire schema`() {
        val fullParams = VerifyToPositionParams(
            uri = "file:///path/to/Example.fst",
            position = Position(24, 8),
            lax = false,
        )
        val fullJson = JsonParser.parseString(FStarJsonCodec.gson.toJson(fullParams)).asJsonObject
        assertEquals("file:///path/to/Example.fst", fullJson["uri"].asString)
        assertEquals(24, fullJson["position"].asJsonObject["line"].asInt)
        assertEquals(8, fullJson["position"].asJsonObject["character"].asInt)
        assertFalse(fullJson["lax"].asBoolean)

        val laxParams = VerifyToPositionParams(
            uri = "file:///path/to/Example.fst",
            position = Position(12, 0),
            lax = true,
        )
        val laxJson = JsonParser.parseString(FStarJsonCodec.gson.toJson(laxParams)).asJsonObject
        assertTrue(laxJson["lax"].asBoolean)
    }

    @Test
    fun `serializes verifyAll, restart, killAndRestartSolver, and empty killAll payloads`() {
        val verifyAllJson = JsonParser.parseString(
            FStarJsonCodec.gson.toJson(VerifyAllParams("file:///a/B.fst")),
        ).asJsonObject
        assertEquals(setOf("uri"), verifyAllJson.keySet())
        assertEquals("file:///a/B.fst", verifyAllJson["uri"].asString)

        val restartJson = JsonParser.parseString(
            FStarJsonCodec.gson.toJson(RestartParams("file:///a/B.fst")),
        ).asJsonObject
        assertEquals(setOf("uri"), restartJson.keySet())

        val killSolverJson = JsonParser.parseString(
            FStarJsonCodec.gson.toJson(KillAndRestartSolverParams("file:///a/B.fst")),
        ).asJsonObject
        assertEquals(setOf("uri"), killSolverJson.keySet())

        val killAllRaw = FStarJsonCodec.gson.toJson(KillAllParams())
        assertEquals("{}", killAllRaw)
    }

    @Test
    fun `round-trips getTranslatedFst and getFStarExe including snake_case fstar_exe field`() {
        val translatedReqJson = FStarJsonCodec.gson.toJson(
            GetTranslatedFstParams("file:///pal/foo.c", Position(14, 4)),
        )
        val translatedReqObj = JsonParser.parseString(translatedReqJson).asJsonObject
        assertEquals("file:///pal/foo.c", translatedReqObj["uri"].asString)
        assertEquals(14, translatedReqObj["position"].asJsonObject["line"].asInt)
        assertEquals(4, translatedReqObj["position"].asJsonObject["character"].asInt)

        val translatedRes = FStarJsonCodec.gson.fromJson(
            """{"uri":"file:///pal/out/Func_foo.fst","position":{"line":42,"character":2}}""",
            GetTranslatedFstResponse::class.java,
        )
        assertEquals("file:///pal/out/Func_foo.fst", translatedRes.uri)
        assertEquals(Position(42, 2), translatedRes.position)

        val nullTranslatedRes = FStarJsonCodec.gson.fromJson("null", GetTranslatedFstResponse::class.java)
        assertNull(nullTranslatedRes)

        val exeRes = FStarJsonCodec.gson.fromJson(
            """{"fstar_exe":"/Users/dev/.opam/default/bin/fstar.exe"}""",
            GetFStarExeResponse::class.java,
        )
        assertEquals("/Users/dev/.opam/default/bin/fstar.exe", exeRes.fstarExe)

        val exeResSerialized = JsonParser.parseString(FStarJsonCodec.gson.toJson(exeRes)).asJsonObject
        assertTrue(exeResSerialized.has("fstar_exe"))
        assertFalse(exeResSerialized.has("fstarExe"))
    }

    @Test
    fun `serializes FStarServerSettings with exact fstarVSCodeAssistant section keys`() {
        val settings = FStarServerSettings(
            verifyOnOpen = true,
            verifyOnSave = false,
            flyCheck = true,
            debug = true,
            showLightCheckIcon = false,
        )
        val obj = JsonParser.parseString(FStarJsonCodec.gson.toJson(settings)).asJsonObject
        assertEquals(
            setOf("verifyOnOpen", "verifyOnSave", "flyCheck", "debug", "showLightCheckIcon"),
            obj.keySet(),
        )
        assertTrue(obj["verifyOnOpen"].asBoolean)
        assertFalse(obj["verifyOnSave"].asBoolean)
        assertTrue(obj["flyCheck"].asBoolean)
        assertTrue(obj["debug"].asBoolean)
        assertFalse(obj["showLightCheckIcon"].asBoolean)
    }

    @Test
    fun `LSP4J MessageJsonHandler binds every custom dollar-fstar method name accurately`() {
        val serverMethods = ServiceEndpoints.getSupportedMethods(FStarLanguageServer::class.java)
        val clientMethods = ServiceEndpoints.getSupportedMethods(FStarLanguageClient::class.java)

        val expectedServerMethods = listOf(
            "$/fstar/verifyToPosition",
            "$/fstar/verifyAll",
            "$/fstar/restart",
            "$/fstar/killAndRestartSolver",
            "$/fstar/killAll",
            "$/fstar/getTranslatedFst",
            "$/fstar/getFStarExe",
        )
        for (method in expectedServerMethods) {
            assertNotNull("Missing @JsonNotification/@JsonRequest method $method on FStarLanguageServer", serverMethods[method])
        }
        assertNotNull("Missing @JsonNotification $/fstar/status on FStarLanguageClient", clientMethods["$/fstar/status"])

        // Verify full JSON-RPC envelope parsing through LSP4J's MessageJsonHandler
        val handler = MessageJsonHandler(serverMethods + clientMethods)

        val statusEnvelope = """
            {
              "jsonrpc": "2.0",
              "method": "${'$'}/fstar/status",
              "params": {
                "uri": "file:///test/Main.fst",
                "fragments": [
                  { "kind": "ok", "range": { "start": { "line": 0, "character": 0 }, "end": { "line": 3, "character": 10 } } }
                ]
              }
            }
        """.trimIndent()
        val statusMsg = handler.parseMessage(statusEnvelope) as NotificationMessage
        assertEquals("$/fstar/status", statusMsg.method)
        val parsedParams = statusMsg.params as StatusNotificationParams
        assertEquals("file:///test/Main.fst", parsedParams.uri)
        assertEquals(1, parsedParams.fragments.size)
        assertEquals(FStarStatusKind.OK, parsedParams.fragments[0].statusKind)

        val exeRequestEnvelope = """
            {
              "jsonrpc": "2.0",
              "id": "7",
              "method": "${'$'}/fstar/getFStarExe",
              "params": { "uri": "file:///test/Main.fst.checked" }
            }
        """.trimIndent()
        val exeMsg = handler.parseMessage(exeRequestEnvelope) as RequestMessage
        assertEquals("$/fstar/getFStarExe", exeMsg.method)
        assertEquals("file:///test/Main.fst.checked", (exeMsg.params as GetFStarExeParams).uri)
    }
}
