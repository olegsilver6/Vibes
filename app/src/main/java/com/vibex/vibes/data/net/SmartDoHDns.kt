package com.vibex.vibes.data.net

import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * DNS resolver that falls back to DNS-over-HTTPS (Cloudflare 1.1.1.1 / Google 8.8.8.8)
 * whenever the system DNS fails or poisons a domain to a loopback/any-local address (e.g. 127.0.0.1).
 */
class SmartDoHDns : Dns {

    private data class CachedEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    )

    private val cache = ConcurrentHashMap<String, CachedEntry>()
    private val hostLocks = ConcurrentHashMap<String, Any>()

    // Uses raw IP-literal DoH URLs with Dns.SYSTEM so it is immune to ISP DNS poisoning
    private val dohClient = OkHttpClient.Builder()
        .dns(Dns.SYSTEM)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    override fun lookup(hostname: String): List<InetAddress> {
        val host = hostname.trim()
        if (host.isEmpty()) throw UnknownHostException("Empty hostname")

        if (isLocalOrLiteralIp(host)) {
            return Dns.SYSTEM.lookup(host)
        }

        val now = System.currentTimeMillis()
        cache[host]?.let { entry ->
            if (entry.expiresAtMs > now && entry.addresses.isNotEmpty()) {
                return entry.addresses
            }
        }

        val lock = hostLocks.computeIfAbsent(host) { Any() }
        synchronized(lock) {
            val checkNow = System.currentTimeMillis()
            cache[host]?.let { entry ->
                if (entry.expiresAtMs > checkNow && entry.addresses.isNotEmpty()) {
                    return entry.addresses
                }
            }

            val systemResult = runCatching { Dns.SYSTEM.lookup(host) }.getOrNull()
            val hasPoisoned = systemResult?.any { isBogusAddress(it) } == true
            val validSystem = systemResult?.filterNot { isBogusAddress(it) }.orEmpty()

            if (!hasPoisoned && validSystem.isNotEmpty()) {
                cache[host] = CachedEntry(validSystem, checkNow + CACHE_TTL_MS)
                return validSystem
            }

            // System DNS failed or returned poisoned loopback/any-local IP — resolve via DoH
            val dohAddresses = resolveViaDoH(host)
            if (dohAddresses.isNotEmpty()) {
                cache[host] = CachedEntry(dohAddresses, checkNow + CACHE_TTL_MS)
                runCatching {
                    Log.i(TAG, "Resolved $host via DoH -> ${dohAddresses.joinToString { it.hostAddress.orEmpty() }}")
                }
                return dohAddresses
            }
        }

        throw UnknownHostException("Failed to resolve $host via system DNS and DoH")
    }

    private fun resolveViaDoH(hostname: String): List<InetAddress> {
        val endpoints = listOf(
            "https://1.1.1.1/dns-query?name=$hostname&type=A",
            "https://8.8.8.8/resolve?name=$hostname&type=A"
        )
        val collected = LinkedHashMap<String, InetAddress>()
        for (url in endpoints) {
            val ips = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-json")
                    .get()
                    .build()
                dohClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string() ?: return@use emptyList()
                    parseDoHJson(body)
                }
            }.getOrElse { err ->
                runCatching { Log.w(TAG, "DoH request failed ($url): ${err.message}") }
                emptyList()
            }

            ips.mapNotNull { ip ->
                runCatching { InetAddress.getByName(ip) }.getOrNull()
            }.filterNot { isBogusAddress(it) }.forEach { addr ->
                addr.hostAddress?.let { key -> collected.putIfAbsent(key, addr) }
            }

            // Stop early once we have >= 2 distinct IPs (e.g., CloudFront); otherwise query next DoH for PoP failover
            if (collected.size >= 2) break
        }
        return collected.values.toList()
    }

    companion object {
        private const val TAG = "SmartDoHDns"
        private const val CACHE_TTL_MS = 10L * 60L * 1000L // 10 minutes
        private val RE_IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

        internal fun isLocalOrLiteralIp(host: String): Boolean {
            if (host.equals("localhost", ignoreCase = true) || host == "127.0.0.1" || host == "::1") {
                return true
            }
            if (RE_IPV4.matches(host) || host.contains(':')) {
                return true
            }
            return false
        }

        internal fun isBogusAddress(addr: InetAddress): Boolean =
            addr.isLoopbackAddress || addr.isAnyLocalAddress

        internal fun parseDoHJson(rawJson: String): List<String> = runCatching {
            val root = Json.parseToJsonElement(rawJson).jsonObject
            val answers = root["Answer"]?.jsonArray ?: return@runCatching emptyList()
            answers.mapNotNull { elem ->
                val obj = elem.jsonObject
                val type = obj["type"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                if (type != 1) return@mapNotNull null // A record only
                val data = obj["data"]?.jsonPrimitive?.content?.trim() ?: return@mapNotNull null
                if (data == "127.0.0.1" || data == "0.0.0.0" || data.startsWith("127.")) null else data
            }
        }.getOrDefault(emptyList())
    }
}
