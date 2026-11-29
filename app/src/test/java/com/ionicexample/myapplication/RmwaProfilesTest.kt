package com.ionicexample.myapplication

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

class RmwaProfilesTest {
    private val token = jwt("""{"sub":"12345","iat":1000,"exp":4600}""")

    private fun jwt(payload: String): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        return listOf("""{"alg":"RS256","typ":"JWT"}""", payload, "signature")
            .joinToString(".") { encoder.encodeToString(it.toByteArray()) }
    }

    private fun profileJson(edit: JSONObject.() -> Unit = {}): String = JSONObject(
        """
        {
          "version": 1,
          "profileId": "ext-1-rmwabrand",
          "environment": "ext-1",
          "channel": "rmwadevelop",
          "context": { "clientId": "rmwabrand", "gymLocation": "999", "email": "member@example.com", "memberId": "$token" }
        }
        """,
    ).apply(edit).toString()

    private fun JSONObject.context(): JSONObject = getJSONObject("context")

    @Test
    fun opensTheProfileOnItsChannelWithTheSharedContext() {
        val file = RmwaProfiles.parse("ext-1-rmwabrand.rmwa-profile.json", profileJson())

        val profile = (file as RmwaProfileFile.Valid).profile
        assertEquals("ext-1-rmwabrand", profile.profileId)
        assertEquals("rmwadevelop", profile.channel)
        assertEquals(4600L, profile.expiresAt)
        assertEquals(
            mapOf(
                "startingRoute" to "/workouts/home",
                "clientId" to "rmwabrand",
                "gymLocation" to "999",
                "email" to "member@example.com",
                "memberId" to token,
                "url" to "https://mwa-api.ext-1.test.co.egym.coffee",
                "language" to "en-US",
                "measurementSystem" to "METRIC",
            ),
            profile.initialContext("/workouts/home"),
        )
    }

    @Test
    fun opensAProductionProfileOnTheProductionHost() {
        val json = profileJson {
            put("environment", "production")
            put("channel", "partnerproduction")
        }

        val profile = (RmwaProfiles.parse("prod.rmwa-profile.json", json) as RmwaProfileFile.Valid).profile
        assertEquals("production", profile.environment)
        assertEquals("partnerproduction", profile.channel)
        assertEquals("https://mwa-api.int.api.egym.com", profile.initialContext("/bioage/home")["url"])
    }

    @Test
    fun expiresAtTheExpClaim() {
        val profile = (RmwaProfiles.parse("p.rmwa-profile.json", profileJson()) as RmwaProfileFile.Valid).profile

        assertFalse(profile.isExpired(nowMillis = 4_599_999))
        assertTrue(profile.isExpired(nowMillis = 4_600_000))
    }

    @Test
    fun rejectsAFileOutsideTheSharedFormatAndSaysWhy() {
        val cases = mapOf(
            "not json" to "it is not a JSON object",
            profileJson { put("version", 2) } to "version must be 1",
            profileJson { put("version", "1") } to "version must be 1",
            profileJson { put("environment", "ext-2") } to "environment must be ext-1 or production",
            profileJson { put("environment", "prod") } to "environment must be ext-1 or production",
            profileJson { remove("channel") } to "it has no channel",
            profileJson { put("channel", " ") } to "channel must be a non-blank string",
            profileJson { put("extra", "x") } to "it has the unknown field extra",
            profileJson { put("context", "x") } to "context must be an object",
            profileJson { context().remove("memberId") } to "it has no context.memberId",
            profileJson { context().remove("email") } to "it has no context.email",
            profileJson { context().put("email", "") } to "context.email must be a non-blank string",
            profileJson { context().put("gymLocation", 999) } to "context.gymLocation must be a non-blank string",
            profileJson { context().put("phone", "1") } to "it has the unknown field context.phone",
            profileJson { context().put("memberId", "not-a-token") } to "context.memberId is not a JWT",
            profileJson { context().put("memberId", jwt("""{"sub":"12345"}""")) } to "context.memberId has no exp claim",
        )
        for ((text, reason) in cases) {
            when (val file = RmwaProfiles.parse("p.rmwa-profile.json", text)) {
                is RmwaProfileFile.Invalid -> assertEquals(text, reason, file.reason)
                is RmwaProfileFile.Valid -> fail("accepted $text")
            }
        }
    }
}
