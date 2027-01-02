package com.fatiguelab.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.fatiguelab.app.data.local.FatigueLabDatabase
import com.fatiguelab.app.data.local.OpenGymCatalogParser
import com.fatiguelab.app.data.remote.ApiResult
import com.fatiguelab.app.data.remote.LiftosaurApiClient
import com.fatiguelab.app.data.security.SecureTokenStore
import com.fatiguelab.app.data.security.TokenCipher
import com.fatiguelab.app.data.security.EncryptedToken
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteWorkoutRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: FatigueLabDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var mapper: ExerciseMapper
    private val clients = mutableListOf<HttpClient>()
    private val requests = mutableListOf<HttpRequestData>()
    private val catalogIds = HashSet<String>()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        database = FatigueLabDatabase.inMemory(context)

        val catalogJson = context.assets.open("opengym_exercises.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val mapJson = context.assets.open("exercise_map.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val catalog = OpenGymCatalogParser.parseDomainExercises(catalogJson)
        catalog.forEach { catalogIds += it.id }
        mapper = ExerciseMapper(
            catalog = catalog,
            staticMappings = ExerciseMapParser.parse(mapJson),
            overrideLookup = { normalized -> database.exerciseMappingOverrideDao().getByNormalizedName(normalized) },
        )

        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val prefsFile = File(temporaryFolder.newFolder("remote-prefs"), "remote.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { prefsFile },
        )
        tokenStore = SecureTokenStore(dataStore, XorTokenCipher(), Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        scope.cancel()
        database.close()
    }

    private fun repository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): RemoteWorkoutRepository {
        val httpClient = HttpClient(MockEngine) {
            expectSuccess = false
            install(ContentNegotiation) { json(LiftosaurApiClient.DefaultJson) }
            engine {
                addHandler { request ->
                    requests += request
                    handler(request)
                }
            }
        }
        clients += httpClient
        val apiClient = LiftosaurApiClient(
            httpClient = httpClient,
            json = LiftosaurApiClient.DefaultJson,
            clock = { FIXED_NOW },
        )
        return RemoteWorkoutRepository(
            database = database,
            tokenStore = tokenStore,
            apiClient = apiClient,
            exerciseMapper = mapper,
            clock = { FIXED_NOW },
        )
    }

    private fun MockRequestHandleScope.json(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        headers: Map<String, String> = emptyMap(),
    ) = respond(
        content = body,
        status = status,
        headers = headersOf(
            *buildList<Pair<String, List<String>>> {
                add(HttpHeaders.ContentType to listOf("application/json"))
                headers.forEach { (k, v) -> add(k to listOf(v)) }
            }.toTypedArray(),
        ),
    )

    private fun successHandler(): suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { request ->
        when (request.url.encodedPath) {
            "/api/v1/programs/current" -> json(
                """
                {"data":{
                  "id":"prog1",
                  "name":"Alt & Üst Vücut Hipertrofi",
                  "text":"# Phase 2\n# Week 1\n## Day 1 - Başlangıç\nSquat / 3x5 / 100kg",
                  "isCurrent":true
                }}
                """.trimIndent(),
            )

            "/api/v1/workout/next" -> json(
                """
                {"data":{"workout":{
                  "programId":"prog1",
                  "programName":"Alt & Üst Vücut Hipertrofi",
                  "dayName":"Alt & Üst Vücut Hipertrofi",
                  "dayData":{"day":4,"week":5,"dayInWeek":4}
                }}}
                """.trimIndent(),
            )

            "/api/v1/exercise-data" -> json(
                """
                {"data":{"exerciseData":[
                  {"key":"customPress_barbell","exerciseName":"Custom Press","rm1":"100kg","muscleMultipliers":{"chest":1,"triceps":0.5}}
                ]}}
                """.trimIndent(),
            )

            "/api/v1/history" -> {
                val cursor = request.url.parameters["cursor"]
                if (cursor == null) {
                    json(
                        """
                        {"data":{"records":[
                          {"id":101,"text":"2026-03-01T10:00:00Z / program: \"Alt & Üst Vücut Hipertrofi\" / dayName: \"Alt & Üst Vücut Hipertrofi\" / week: 5 / dayInWeek: 4 / exercises: {\n  Squat, Barbell / 3x5 100kg @8 / warmup: 1x5 60kg\n  Custom Press / 4x8 70kg @8.5\n  Tamamen Bilinmeyen / 3x10 20kg\n}"}
                        ],"hasMore":true,"nextCursor":"cursor-2"}}
                        """.trimIndent(),
                    )
                } else {
                    assertEquals("cursor-2", cursor)
                    json(
                        """
                        {"data":{"records":[
                          {"id":102,"text":"2026-03-02T10:00:00Z / exercises: {\n  Bench Press, Barbell / 5x5 80kg @8\n}"}
                        ],"hasMore":false}}
                        """.trimIndent(),
                    )
                }
            }

            else -> error("Beklenmeyen yol: ${request.url.encodedPath}")
        }
    }

    @Test
    fun sync_fetchesReadOnlyDataMapsExercisesAndPersistsIdempotently() = runBlocking {
        tokenStore.saveToken("lftsk_remote_test")
        val repo = repository(successHandler())

        val result = repo.sync()

        assertTrue("Senkronizasyon başarılı olmalı: $result", result is SyncResult.Success)
        val success = result as SyncResult.Success
        assertEquals(FIXED_NOW, success.syncedAtEpochMillis)
        assertEquals(2, success.sessionsSynced)
        assertEquals(15, success.setsSynced)
        assertFalse(success.isDemoData)

        val position = success.programPosition
        assertNotNull(position)
        assertEquals(2, position!!.phase)
        assertEquals(5, position.week)
        assertEquals(4, position.day)
        assertEquals(
            "Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi",
            position.rawLabel,
        )

        val state = repo.getProgramState()
        assertNotNull(state)
        assertEquals(position.rawLabel, state!!.rawLabel)
        assertEquals("Alt & Üst Vücut Hipertrofi", state.activeProgramName)
        assertFalse(state.isDemoData)
        assertEquals(FIXED_NOW, state.lastSyncEpochMillis)

        val sessions = repo.getSessions()
        assertEquals(2, sessions.size)
        val older = sessions.single { it.remoteId == "101" }
        val newer = sessions.single { it.remoteId == "102" }

        assertEquals("Faz 2 • Hafta 5 • Gün 4 — Alt & Üst Vücut Hipertrofi", older.label)
        assertEquals(4340.0, older.totalTonnageKg, 0.01)
        assertFalse(older.isDemoData)
        assertEquals(newer.label, older.label) // 102'de gün adı yok → konum gün adına düşer
        assertEquals(2000.0, newer.totalTonnageKg, 0.01)

        val olderSets = repo.getSetsForSession(older.id)
        // 101: 3 Squat + 4 Custom Press + 3 bilinmeyen = 10 çalışma seti (warmup hariç)
        assertEquals(10, olderSets.size)
        assertEquals((0 until 10).toList(), olderSets.map { it.setOrder })

        val squatSets = olderSets.filter { it.exerciseName == "Squat" }
        assertEquals(3, squatSets.size)
        assertTrue(squatSets.all { it.openGymId == "0043" && it.weightKg == 100.0 && it.reps == 5 && it.rpe == 8.0 })
        assertEquals(116.67, squatSets.first().estimated1RmKg!!, 0.01)

        val customSets = olderSets.filter { it.exerciseName == "Custom Press" }
        assertEquals(4, customSets.size)
        assertNotNull("Kas override fallback'i Custom Press'i eşlemeli", customSets.first().openGymId)
        assertTrue(customSets.first().openGymId!! in catalogIds)
        assertTrue(customSets.all { it.weightKg == 70.0 && it.reps == 8 && it.rpe == 8.5 })

        val unknownSets = olderSets.filter { it.exerciseName == "Tamamen Bilinmeyen" }
        assertEquals(3, unknownSets.size)
        assertTrue("Eşleşmeyen egzersiz güvenli biçimde null openGymId ile kaydedilmeli", unknownSets.all { it.openGymId == null })

        val newerSets = repo.getSetsForSession(newer.id)
        assertEquals(5, newerSets.size)
        assertTrue(newerSets.all { it.openGymId == "0025" && it.weightKg == 80.0 && it.reps == 5 })

        assertTrue("Tüm istekler GET olmalı", requests.all { it.method == HttpMethod.Get })
        assertTrue(requests.all { it.headers[HttpHeaders.Authorization] == "Bearer lftsk_remote_test" })
        assertTrue(requests.any { it.url.encodedPath == "/api/v1/history" && it.url.parameters["cursor"] == "cursor-2" })
        assertEquals("lftsk_remote_test", tokenStore.getToken())

        // İkinci senkronizasyon idempotent olmalı: kopya oturum/set oluşmamalı.
        val second = repo.sync() as SyncResult.Success
        assertEquals(2, second.sessionsSynced)
        assertEquals(15, second.setsSynced)
        assertEquals(2, repo.getSessions().size)
        assertEquals(15, database.completedSetDao().count())
    }

    @Test
    fun sync_replacesDemoSessionsWithRealData() = runBlocking {
        val demoProvider = DemoWorkoutDataProvider(mapper, clock = { FIXED_NOW })
        val mockRepository = MockLiftosaurRepository(database, demoProvider)
        mockRepository.seedDemoData()
        assertEquals(8, mockRepository.getSessions().size)

        tokenStore.saveToken("lftsk_remote_test")
        val repo = repository(successHandler())
        val result = repo.sync() as SyncResult.Success

        assertEquals(2, result.sessionsSynced)
        assertEquals(2, repo.getSessions().size)
        assertTrue(repo.getSessions().none { it.isDemoData })
        assertFalse(repo.getProgramState()!!.isDemoData)
    }

    @Test
    fun sync_whenTokenMissing_returnsNotConfiguredWithoutNetworkCall() = runBlocking {
        val repo = repository { error("Ağ isteği yapılmamalı") }

        val result = repo.sync()

        assertTrue(result is SyncResult.Failure)
        val failure = result as SyncResult.Failure
        assertEquals(SyncFailureReason.NOT_CONFIGURED, failure.reason)
        assertTrue(requests.isEmpty())
        assertNull(repo.getProgramState())
    }

    @Test
    fun sync_mapsApiErrorsToTypedSyncFailures() = runBlocking {
        tokenStore.saveToken("lftsk_remote_test")

        val unauthorized = repository {
            json(
                """{"error":{"code":"unauthorized","message":"Invalid API key"}}""",
                status = HttpStatusCode.Unauthorized,
            )
        }.sync() as SyncResult.Failure
        assertEquals(SyncFailureReason.UNAUTHORIZED, unauthorized.reason)
        assertEquals(401, unauthorized.httpStatus)
        assertEquals("Invalid API key", unauthorized.message)

        requests.clear()
        val rateLimited = repository {
            json(
                """{"error":{"code":"rate_limited","message":"Slow down"}}""",
                status = HttpStatusCode.TooManyRequests,
                headers = mapOf(HttpHeaders.RetryAfter to "45"),
            )
        }.sync() as SyncResult.Failure
        assertEquals(SyncFailureReason.RATE_LIMITED, rateLimited.reason)
        assertEquals(45L, rateLimited.retryAfterSeconds)

        requests.clear()
        val network = repository { throw IOException("offline") }.sync() as SyncResult.Failure
        assertEquals(SyncFailureReason.NETWORK_ERROR, network.reason)
        assertNotNull(network.cause)

        requests.clear()
        val parse = repository { json("bozuk-json", status = HttpStatusCode.OK) }.sync() as SyncResult.Failure
        assertEquals(SyncFailureReason.PARSE_ERROR, parse.reason)
    }

    @Test
    fun sync_whenApiKeyClearedMidway_returnsConfigurationFailureOnNextSync() = runBlocking {
        tokenStore.saveToken("lftsk_remote_test")
        val repo = repository(successHandler())
        assertTrue(repo.sync() is SyncResult.Success)

        tokenStore.clearToken()

        val result = repo.sync()
        assertTrue(result is SyncResult.Failure)
        assertEquals(SyncFailureReason.NOT_CONFIGURED, (result as SyncResult.Failure).reason)
    }

    private class XorTokenCipher : TokenCipher {
        private val key = "remote-test-key".toByteArray(Charsets.UTF_8)

        override fun encrypt(plaintext: String): EncryptedToken {
            val bytes = plaintext.toByteArray(Charsets.UTF_8)
            val out = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor key[i % key.size].toInt()).toByte() }
            return EncryptedToken(
                ciphertextBase64 = Base64.getEncoder().encodeToString(out),
                ivBase64 = "cmVtb3RlLWl2",
            )
        }

        override fun decrypt(ciphertextBase64: String, ivBase64: String): String? {
            if (ivBase64 != "cmVtb3RlLWl2") return null
            return try {
                val bytes = Base64.getDecoder().decode(ciphertextBase64)
                val out = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor key[i % key.size].toInt()).toByte() }
                String(out, Charsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }

    companion object {
        private const val FIXED_NOW = 1_800_000_000_000L
    }
}
