package com.fatiguelab.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LiftosaurApiClientTest {

    private val clients = mutableListOf<HttpClient>()
    private val requests = mutableListOf<HttpRequestData>()

    @After
    fun tearDown() {
        clients.forEach { runCatching { it.close() } }
        clients.clear()
    }

    private fun client(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): LiftosaurApiClient {
        val httpClient = HttpClient(MockEngine) {
            expectSuccess = false
            install(ContentNegotiation) {
                json(LiftosaurApiClient.DefaultJson)
            }
            engine {
                addHandler { request ->
                    requests += request
                    handler(request)
                }
            }
        }
        clients += httpClient
        return LiftosaurApiClient(
            httpClient = httpClient,
            json = LiftosaurApiClient.DefaultJson,
            clock = { FIXED_NOW },
        )
    }

    private fun MockRequestHandleScope.jsonResponse(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        extraHeaders: Map<String, String> = emptyMap(),
    ) = respond(
        content = body,
        status = status,
        headers = headersOf(
            *buildList<Pair<String, List<String>>> {
                add(HttpHeaders.ContentType to listOf("application/json"))
                extraHeaders.forEach { (key, value) -> add(key to listOf(value)) }
            }.toTypedArray(),
        ),
    )

    @Test
    fun getCurrentProgram_success_parsesProgramAndSendsBearerAuth() = runTest {
        val api = client {
            jsonResponse(
                """
                {
                  "data": {
                    "id": "prog123",
                    "name": "Alt & Üst Vücut Hipertrofi",
                    "text": "# Week 5\n## Day 4 - Alt & Üst Vücut Hipertrofi\nSquat / 3x8 / 100kg",
                    "isCurrent": true,
                    "unexpectedField": "ignored"
                  }
                }
                """.trimIndent(),
            )
        }

        val result = api.getCurrentProgram("lftsk_test_key")

        assertTrue(result is ApiResult.Success)
        val program = (result as ApiResult.Success).data
        assertEquals("prog123", program.id)
        assertEquals("Alt & Üst Vücut Hipertrofi", program.name)
        assertTrue(program.text.contains("# Week 5"))
        assertTrue(program.isCurrent)

        assertEquals(1, requests.size)
        val request = requests.first()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("Bearer lftsk_test_key", request.headers[HttpHeaders.Authorization])
        assertEquals("/api/v1/programs/current", request.url.encodedPath)
        assertFalse("API anahtarı toString içinde yer almamalı", api.toString().contains("lftsk_test_key"))
    }

    @Test
    fun listPrograms_parsesProgramsEnvelope() = runTest {
        val api = client {
            jsonResponse(
                """{"data":{"programs":[{"id":"a","name":"5/3/1","isCurrent":true},{"id":"b","name":"GZCLP","isCurrent":false}]}}""",
            )
        }

        val result = api.listPrograms("lftsk_x")

        assertTrue(result is ApiResult.Success)
        val programs = (result as ApiResult.Success).data
        assertEquals(2, programs.size)
        assertEquals("a", programs[0].id)
        assertTrue(programs[0].isCurrent)
        assertFalse(programs[1].isCurrent)
        assertEquals("/api/v1/programs", requests.single().url.encodedPath)
    }

    @Test
    fun unauthorized401_returnsUnauthorizedWithErrorMessage() = runTest {
        val api = client {
            jsonResponse(
                """{"error":{"code":"unauthorized","message":"Invalid API key"}}""",
                status = HttpStatusCode.Unauthorized,
            )
        }

        val result = api.getCurrentProgram("lftsk_invalid")

        assertTrue(result is ApiResult.Unauthorized)
        val error = result as ApiResult.Unauthorized
        assertEquals(401, error.statusCode)
        assertEquals("Invalid API key", error.message)
    }

    @Test
    fun forbidden403_returnsUnauthorizedWithStatus403() = runTest {
        val api = client {
            jsonResponse(
                """{"error":{"code":"forbidden","message":"No active subscription"}}""",
                status = HttpStatusCode.Forbidden,
            )
        }

        val result = api.getExerciseData("lftsk_valid")

        assertTrue(result is ApiResult.Unauthorized)
        val error = result as ApiResult.Unauthorized
        assertEquals(403, error.statusCode)
        assertEquals("No active subscription", error.message)
    }

    @Test
    fun rateLimited429_parsesRetryAfterSeconds() = runTest {
        val api = client {
            jsonResponse(
                """{"error":{"code":"rate_limited","message":"Too many requests"}}""",
                status = HttpStatusCode.TooManyRequests,
                extraHeaders = mapOf(HttpHeaders.RetryAfter to "30"),
            )
        }

        val result = api.getCurrentProgram("lftsk_valid")

        assertTrue(result is ApiResult.RateLimited)
        val error = result as ApiResult.RateLimited
        assertEquals(30L, error.retryAfterSeconds)
        assertEquals("Too many requests", error.message)
    }

    @Test
    fun rateLimited429_withoutRetryAfter_returnsNullRetryAfter() = runTest {
        val api = client {
            jsonResponse(
                """{"error":{"code":"rate_limited","message":"Slow down"}}""",
                status = HttpStatusCode.TooManyRequests,
            )
        }

        val result = api.getCurrentProgram("lftsk_valid")

        assertTrue(result is ApiResult.RateLimited)
        assertNull((result as ApiResult.RateLimited).retryAfterSeconds)
    }

    @Test
    fun malformedJson_returnsParseError() = runTest {
        val api = client {
            jsonResponse("""{"data": {"id": "abc", "text": """) // bozuk JSON
        }

        val result = api.getCurrentProgram("lftsk_valid")

        assertTrue(result is ApiResult.ParseError)
        assertTrue((result as ApiResult.ParseError).message.isNotBlank())
    }

    @Test
    fun jsonWithMissingDataField_returnsParseError() = runTest {
        val api = client {
            jsonResponse("""{"unexpected": true}""")
        }

        val result = api.getCurrentProgram("lftsk_valid")

        assertTrue(result is ApiResult.ParseError)
    }

    @Test
    fun networkException_returnsNetworkError() = runTest {
        val api = client {
            throw IOException("connection refused")
        }

        val result = api.getCurrentProgram("lftsk_valid")

        assertTrue(result is ApiResult.NetworkError)
        val error = result as ApiResult.NetworkError
        assertTrue(error.message.isNotBlank())
        assertNotNull(error.cause)
    }

    @Test
    fun httpServerError_returnsHttpErrorWithCodeAndMessage() = runTest {
        val api = client {
            jsonResponse(
                """{"error":{"code":"internal_error","message":"Something broke"}}""",
                status = HttpStatusCode.InternalServerError,
            )
        }

        val result = api.getCurrentProgram("lftsk_valid")

        assertTrue(result is ApiResult.HttpError)
        val error = result as ApiResult.HttpError
        assertEquals(500, error.statusCode)
        assertEquals("Something broke", error.message)
        assertEquals("internal_error", error.errorCode)
    }

    @Test
    fun blankApiKey_failsFastWithoutNetworkCall() = runTest {
        val api = client { error("Ağ isteği yapılmamalı") }

        val result = api.getCurrentProgram("   ")

        assertTrue(result is ApiResult.Unauthorized)
        assertTrue("Ağ isteği yapılmamalı", requests.isEmpty())
    }

    @Test
    fun apiKeyWithoutLftskPrefix_failsFastWithoutNetworkCall() = runTest {
        val api = client { error("Ağ isteği yapılmamalı") }

        val result = api.getCurrentProgram("sk_not_liftosaur")

        assertTrue(result is ApiResult.Unauthorized)
        assertTrue((result as ApiResult.Unauthorized).message.orEmpty().contains("lftsk_"))
        assertTrue("Ağ isteği yapılmamalı", requests.isEmpty())
    }

    @Test
    fun historyPagination_followsNextCursorAndCollectsAllRecords() = runTest {
        val api = client { request ->
            val cursor = request.url.parameters["cursor"]
            when (cursor) {
                null -> jsonResponse(
                    """
                    {"data":{"records":[
                      {"id":3,"text":"page1-record3"},
                      {"id":2,"text":"page1-record2"}
                    ],"hasMore":true,"nextCursor":2}}
                    """.trimIndent(),
                )

                "2" -> jsonResponse(
                    """
                    {"data":{"records":[
                      {"id":1,"text":"page2-record1"}
                    ],"hasMore":false}}
                    """.trimIndent(),
                )

                else -> error("Beklenmeyen cursor: $cursor")
            }
        }

        val result = api.getAllHistory("lftsk_valid", pageSize = 2)

        assertTrue(result is ApiResult.Success)
        val records = (result as ApiResult.Success).data
        assertEquals(listOf("3", "2", "1"), records.map { it.id })
        assertEquals(2, requests.size)
        assertEquals("2", requests[0].url.parameters["limit"])
        assertNull(requests[0].url.parameters["cursor"])
        assertEquals("2", requests[1].url.parameters["cursor"])
    }

    @Test
    fun historyPagination_deduplicatesRepeatedRecordIdsAcrossPages() = runTest {
        val api = client { request ->
            val cursor = request.url.parameters["cursor"]
            when (cursor) {
                null -> jsonResponse(
                    """{"data":{"records":[{"id":1,"text":"first"},{"id":2,"text":"second"}],"hasMore":true,"nextCursor":"c2"}}""",
                )

                "c2" -> jsonResponse(
                    """{"data":{"records":[{"id":2,"text":"second-again"},{"id":3,"text":"third"}],"hasMore":false}}""",
                )

                else -> error("Beklenmeyen cursor: $cursor")
            }
        }

        val result = api.getAllHistory("lftsk_valid", pageSize = 2)

        assertTrue(result is ApiResult.Success)
        assertEquals(listOf("1", "2", "3"), (result as ApiResult.Success).data.map { it.id })
        assertEquals("first", result.data[0].text)
        assertEquals("second", result.data[1].text)
    }

    @Test
    fun getAllHistory_defaultPageSizeIs200() = runTest {
        val api = client {
            jsonResponse("""{"data":{"records":[],"hasMore":false}}""")
        }

        val result = api.getAllHistory("lftsk_valid")

        assertTrue(result is ApiResult.Success)
        assertEquals("200", requests.single().url.parameters["limit"])
        assertEquals("/api/v1/history", requests.single().url.encodedPath)
        assertEquals("Bearer lftsk_valid", requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun historyPagination_breaksWhenServerRepeatsSameCursor() = runTest {
        val api = client {
            jsonResponse(
                """{"data":{"records":[{"id":9,"text":"rec"}],"hasMore":true,"nextCursor":"same-cursor"}}""",
            )
        }

        val result = api.getAllHistory("lftsk_valid", pageSize = 1, maxPages = 10)

        assertTrue(result is ApiResult.Success)
        assertEquals(1, (result as ApiResult.Success).data.size)
        assertEquals("Döngü koruması aynı cursor'da durmalı", 2, requests.size)
    }

    @Test
    fun historyPagination_stopsAtMaxPages() = runTest {
        var page = 0
        val api = client {
            page++
            jsonResponse(
                """{"data":{"records":[{"id":${page},"text":"rec-$page"}],"hasMore":true,"nextCursor":"cursor-$page"}}""",
            )
        }

        val result = api.getAllHistory("lftsk_valid", pageSize = 1, maxPages = 3)

        assertTrue(result is ApiResult.Success)
        val records = (result as ApiResult.Success).data
        assertEquals(listOf("1", "2", "3"), records.map { it.id })
        assertEquals(3, requests.size)
    }

    @Test
    fun historyPagination_fallsBackToOffsetWhenNextCursorMissing() = runTest {
        val api = client { request ->
            val offset = request.url.parameters["offset"]
            when (offset) {
                null -> jsonResponse(
                    """{"data":{"records":[{"id":5,"text":"r5"},{"id":4,"text":"r4"}],"hasMore":true}}""",
                )

                "2" -> jsonResponse(
                    """{"data":{"records":[{"id":3,"text":"r3"}],"hasMore":false}}""",
                )

                else -> error("Beklenmeyen offset: $offset")
            }
        }

        val result = api.getAllHistory("lftsk_valid", pageSize = 2)

        assertTrue(result is ApiResult.Success)
        assertEquals(listOf("5", "4", "3"), (result as ApiResult.Success).data.map { it.id })
        assertEquals(2, requests.size)
        assertEquals("2", requests[1].url.parameters["offset"])
    }

    @Test
    fun historyPagination_offsetIgnoredByServer_doesNotLoopForever() = runTest {
        val api = client {
            jsonResponse(
                """{"data":{"records":[{"id":7,"text":"r7"}],"hasMore":true}}""",
            )
        }

        val result = api.getAllHistory("lftsk_valid", pageSize = 1, maxPages = 50)

        assertTrue(result is ApiResult.Success)
        assertEquals(listOf("7"), (result as ApiResult.Success).data.map { it.id })
        assertTrue("Sonsuz döngü olmamalı, istek sayısı: ${requests.size}", requests.size <= 3)
    }

    @Test
    fun historyPage_carriesStartEndDateAndLimitParameters() = runTest {
        val api = client {
            jsonResponse("""{"data":{"records":[],"hasMore":false}}""")
        }

        val result = api.getHistoryPage(
            apiKey = "lftsk_valid",
            limit = 25,
            startDate = "2026-01-01",
            endDate = "2026-03-01",
        )

        assertTrue(result is ApiResult.Success)
        val request = requests.single()
        assertEquals("/api/v1/history", request.url.encodedPath)
        assertEquals("25", request.url.parameters["limit"])
        assertEquals("2026-01-01", request.url.parameters["startDate"])
        assertEquals("2026-03-01", request.url.parameters["endDate"])
    }

    @Test
    fun exerciseData_parses1RmAndMuscleOverrides() = runTest {
        val api = client {
            jsonResponse(
                """
                {"data":{"exerciseData":[
                  {
                    "key":"squat_barbell",
                    "exerciseName":"Squat",
                    "rm1":"315lb",
                    "rounding":5,
                    "muscleMultipliers":{"quads":1,"glutes":0.5,"hamstrings":0.5},
                    "isUnilateral":false,
                    "notes":"Derinlik iyi"
                  },
                  {
                    "key":"benchPress_barbell",
                    "exerciseName":"Bench Press",
                    "rm1":"140kg",
                    "muscleOverrides":{"chest":1,"triceps":0.5}
                  }
                ]}}
                """.trimIndent(),
            )
        }

        val result = api.getExerciseData("lftsk_valid")

        assertTrue(result is ApiResult.Success)
        val data = (result as ApiResult.Success).data
        assertEquals(2, data.size)

        val squat = data[0]
        assertEquals("squat_barbell", squat.key)
        assertEquals("Squat", squat.exerciseName)
        assertEquals(315.0 * 0.45359237, squat.rm1Kg!!, 0.02)
        assertEquals("315lb", squat.rm1Raw)
        assertEquals(5.0, squat.rounding!!, 0.0001)
        assertEquals(1.0, squat.muscleMultipliers["quads"]!!, 0.0001)
        assertEquals(0.5, squat.muscleMultipliers["glutes"]!!, 0.0001)
        assertEquals(false, squat.isUnilateral)
        assertEquals("Derinlik iyi", squat.notes)

        val bench = data[1]
        assertEquals(140.0, bench.rm1Kg!!, 0.0001)
        assertEquals(1.0, bench.muscleMultipliers["chest"]!!, 0.0001)
        assertEquals(0.5, bench.muscleMultipliers["triceps"]!!, 0.0001)
    }

    @Test
    fun exerciseDataByKey_usesKeyInPath() = runTest {
        val api = client {
            jsonResponse(
                """{"data":{"key":"squat_barbell","exerciseName":"Squat","rm1":"100kg","muscleMultipliers":{"quads":1}}}""",
            )
        }

        val result = api.getExerciseData("lftsk_valid", "squat_barbell")

        assertTrue(result is ApiResult.Success)
        assertEquals("/api/v1/exercise-data/squat_barbell", requests.single().url.encodedPath)
    }

    @Test
    fun getNextWorkout_parsesDayDataAndPositionFields() = runTest {
        val api = client {
            jsonResponse(
                """
                {"data":{"workout":{
                  "programId":"prog1",
                  "programName":"Alt & Üst Vücut Hipertrofi",
                  "dayName":"Alt & Üst Vücut Hipertrofi",
                  "dayData":{"day":4,"week":5,"dayInWeek":4}
                }}}
                """.trimIndent(),
            )
        }

        val result = api.getNextWorkout("lftsk_valid")

        assertTrue(result is ApiResult.Success)
        val next = (result as ApiResult.Success).data
        assertNotNull(next)
        assertEquals("prog1", next!!.programId)
        assertEquals("Alt & Üst Vücut Hipertrofi", next.programName)
        assertEquals(4, next.day)
        assertEquals(5, next.week)
        assertEquals(4, next.dayInWeek)
        assertEquals("/api/v1/workout/next", requests.single().url.encodedPath)
    }

    @Test
    fun allRequestsSentByClientAreReadOnlyGetRequests() = runTest {
        val api = client { request ->
            when (request.url.encodedPath) {
                "/api/v1/programs/current" -> jsonResponse("""{"data":{"id":"p","name":"n","text":"","isCurrent":true}}""")
                "/api/v1/programs" -> jsonResponse("""{"data":{"programs":[]}}""")
                "/api/v1/history" -> jsonResponse("""{"data":{"records":[],"hasMore":false}}""")
                "/api/v1/exercise-data" -> jsonResponse("""{"data":{"exerciseData":[]}}""")
                "/api/v1/workout/next" -> jsonResponse("""{"data":{"workout":null}}""")
                else -> error("Beklenmeyen yol: ${request.url.encodedPath}")
            }
        }

        api.getCurrentProgram("lftsk_valid")
        api.listPrograms("lftsk_valid")
        api.getHistoryPage("lftsk_valid")
        api.getExerciseData("lftsk_valid")
        api.getNextWorkout("lftsk_valid")

        assertTrue(requests.isNotEmpty())
        assertTrue(
            "İstemci yalnızca salt-okunur GET çağrısı yapmalı",
            requests.all { it.method == HttpMethod.Get },
        )
    }

    companion object {
        private const val FIXED_NOW = 1_800_000_000_000L
    }
}
