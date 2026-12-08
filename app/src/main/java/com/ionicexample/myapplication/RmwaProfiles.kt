package com.ionicexample.myapplication

import android.content.Context
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * The RMWA mode (README, section 7): local profiles that open Workouts and Bioage as a partner member on ext-1 or
 * production. scripts/rmwa-profile.sh writes them into app/src/debug/assets/rmwa-profiles, which git ignores and only
 * a debug build carries, so a release build never holds a token.
 */
object RmwaProfiles {
    private const val ASSET_DIR = "rmwa-profiles"
    private const val SUFFIX = ".rmwa-profile.json"

    /** The mwa-api host of each supported environment, without /mwa/api: the MWA adds it. */
    private val mwaApiUrls = mapOf(
        "ext-1" to "https://mwa-api.ext-1.test.co.egym.coffee",
        "production" to "https://mwa-api.int.api.egym.com",
    )
    private val profileFields = setOf("version", "profileId", "environment", "channel", "context")
    private val contextFields = setOf("clientId", "gymLocation", "email", "memberId")

    /** Every profile file in the assets, valid or not, sorted by name. Empty in a release build. */
    fun load(context: Context): List<RmwaProfileFile> {
        val names = try {
            context.assets.list(ASSET_DIR).orEmpty()
        } catch (e: IOException) {
            emptyArray()
        }
        return names.filter { it.endsWith(SUFFIX) }.sorted().map { name ->
            try {
                parse(name, context.assets.open("$ASSET_DIR/$name").bufferedReader().use { it.readText() })
            } catch (e: IOException) {
                RmwaProfileFile.Invalid(name, "the app cannot read it")
            }
        }
    }

    fun parse(fileName: String, text: String): RmwaProfileFile {
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            // Not e.message: the parser quotes the file, token included.
            return RmwaProfileFile.Invalid(fileName, "it is not a JSON object")
        }
        return try {
            RmwaProfileFile.Valid(fileName, profile(json))
        } catch (e: InvalidProfileException) {
            RmwaProfileFile.Invalid(fileName, e.reason)
        }
    }

    private fun profile(json: JSONObject): RmwaProfile {
        json.requireExactly(profileFields, "")
        if (json.get("version") != 1) invalid("version must be 1")
        val environment = json.requireString("environment", "environment")
        val mwaApiUrl = mwaApiUrls[environment] ?: invalid("environment must be ${mwaApiUrls.keys.joinToString(" or ")}")
        val context = json.get("context") as? JSONObject ?: invalid("context must be an object")
        context.requireExactly(contextFields, "context.")
        val memberId = context.requireString("memberId", "context.memberId")
        return RmwaProfile(
            profileId = json.requireString("profileId", "profileId"),
            environment = environment,
            channel = json.requireString("channel", "channel"),
            clientId = context.requireString("clientId", "context.clientId"),
            gymLocation = context.requireString("gymLocation", "context.gymLocation"),
            email = context.requireString("email", "context.email"),
            memberId = memberId,
            mwaApiUrl = mwaApiUrl,
            expiresAt = expiryOf(memberId),
        )
    }

    /** The exp claim of the memberId token, read without checking the signature: mwa-api checks it. */
    @OptIn(ExperimentalEncodingApi::class)
    private fun expiryOf(token: String): Long {
        val parts = token.split('.')
        if (parts.size != 3) invalid("context.memberId is not a JWT")
        val payload = try {
            val bytes = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(parts[1])
            JSONObject(bytes.decodeToString())
        } catch (e: IllegalArgumentException) {
            invalid("context.memberId is not a JWT")
        } catch (e: JSONException) {
            invalid("context.memberId is not a JWT")
        }
        val exp = payload.opt("exp") as? Number ?: invalid("context.memberId has no exp claim")
        return exp.toLong()
    }

    private fun JSONObject.requireExactly(fields: Set<String>, prefix: String) {
        val names = keys().asSequence().toSet()
        val missing = (fields - names).sorted()
        if (missing.isNotEmpty()) invalid("it has no ${missing.joinToString { prefix + it }}")
        val unknown = (names - fields).sorted()
        if (unknown.isNotEmpty()) invalid("it has the unknown field ${unknown.joinToString { prefix + it }}")
    }

    private fun JSONObject.requireString(name: String, path: String): String {
        val value = get(name)
        if (value !is String || value.isBlank()) invalid("$path must be a non-blank string")
        return value
    }

    private fun invalid(reason: String): Nothing = throw InvalidProfileException(reason)

    private class InvalidProfileException(val reason: String) : Exception(reason)
}

sealed class RmwaProfileFile(val fileName: String) {
    class Valid(fileName: String, val profile: RmwaProfile) : RmwaProfileFile(fileName)

    /** [reason] never quotes the file, so it can show on screen. */
    class Invalid(fileName: String, val reason: String) : RmwaProfileFile(fileName)
}

/** Not a data class, so its toString never prints the token. */
class RmwaProfile(
    val profileId: String,
    /** ext-1 or production. */
    val environment: String,
    val channel: String,
    val clientId: String,
    private val gymLocation: String,
    private val email: String,
    private val memberId: String,
    private val mwaApiUrl: String,
    /** The token's exp claim, in seconds since the epoch. */
    val expiresAt: Long,
) {
    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean = nowMillis / 1000 >= expiresAt

    fun initialContext(startingRoute: String): Map<String, Any?> = mapOf(
        "startingRoute" to startingRoute,
        "clientId" to clientId,
        "gymLocation" to gymLocation,
        // Workouts signs in only with an email next to the token.
        "email" to email,
        "memberId" to memberId,
        // Without url the MWA calls the mwa-api host of its own build.
        "url" to mwaApiUrl,
        "language" to "en-US",
        "measurementSystem" to "METRIC",
    )
}
