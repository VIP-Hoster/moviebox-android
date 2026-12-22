package com.viphoster.moviebox.data
import retrofit2.http.Path
import org.json.JSONObject
import okhttp3.Request
import okhttp3.Dns
import java.util.concurrent.ConcurrentHashMap
import java.net.UnknownHostException
import java.net.InetAddress
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

interface MovieBoxApi {
    @GET("/api/auth/config")
    suspend fun getAuthConfig(): AuthConfigResponse

    @POST("/api/login")
    suspend fun adminLogin(@Body req: LoginRequest): LoginResponse

    @POST("/api/auth/google")
    suspend fun authGoogle(@Body req: GoogleAuthRequest): GoogleAuthResponse

    @POST("/api/auth/google/bind")
    suspend fun bindGoogleInvite(@Body req: GoogleBindRequest): GoogleAuthResponse

    @GET("/api/me")
    suspend fun getMe(@Header("Authorization") bearer: String): MeResponse

        @POST("/api/admin/sync")
    suspend fun adminSync(@Header("Authorization") bearer: String): Map<String, Any>

    @POST("/api/admin/media/public-all")
    suspend fun adminPublicAll(@Header("Authorization") bearer: String): Map<String, Any>

    @POST("/api/admin/media/private-all")
    suspend fun adminPrivateAll(@Header("Authorization") bearer: String): Map<String, Any>

    @POST("/api/admin/media/{fileId}/visibility")
    suspend fun setMediaVisibility(
        @Header("Authorization") bearer: String,
        @Path("fileId") fileId: String,
        @Body body: Map<String, Boolean>
    ): Map<String, Any>

    @POST("/api/admin/media/{fileId}/adult")
    suspend fun setMediaAdult(
        @Header("Authorization") bearer: String,
        @Path("fileId") fileId: String,
        @Body body: Map<String, Boolean>
    ): Map<String, Any>

        @GET("/api/trailer/{itemId}")
    suspend fun getTrailer(
        @Header("Authorization") bearer: String,
        @Path("itemId") itemId: String
    ): Map<String, Any>

    @GET("/api/catalog")
    suspend fun getCatalog(@Header("Authorization") bearer: String): CatalogResponse

    @GET("/api/user/profile")
    suspend fun getUserProfile(@Header("Authorization") bearer: String): ProfileResponse

    @POST("/api/user/profile")
    suspend fun saveUserProfile(
        @Header("Authorization") bearer: String,
        @Body body: UserProfileData
    ): ProfileResponse
}

object ApiClient {
    const val BASE_URL = "https://moviebox-cloud-es4o.onrender.com"

    private val dnsCache: ConcurrentHashMap<String, List<InetAddress>> = ConcurrentHashMap()

    private val dohFallbackDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            try {
                val sys = Dns.SYSTEM.lookup(hostname)
                if (sys.isNotEmpty()) {
                    dnsCache[hostname] = sys
                    return sys
                }
            } catch (_: UnknownHostException) {
            }

            dnsCache[hostname]?.takeIf { it.isNotEmpty() }?.let { return it }

            val bootstrapClient = OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()

            val dohUrls = listOf(
                "https://1.1.1.1/dns-query?name=$hostname&type=A",
                "https://1.0.0.1/dns-query?name=$hostname&type=A",
                "https://8.8.8.8/resolve?name=$hostname&type=A"
            )

            for (url in dohUrls) {
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("Accept", "application/dns-json")
                        .build()
                    bootstrapClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            val answers = JSONObject(body).optJSONArray("Answer")
                            val resolved = mutableListOf<InetAddress>()
                            if (answers != null) {
                                for (i in 0 until answers.length()) {
                                    val entry = answers.getJSONObject(i)
                                    if (entry.optInt("type") == 1) {
                                        val ip = entry.optString("data").trim()
                                        if (ip.isNotEmpty()) {
                                            resolved.add(InetAddress.getByName(ip))
                                        }
                                    }
                                }
                            }
                            if (resolved.isNotEmpty()) {
                                dnsCache[hostname] = resolved
                                return resolved
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            throw UnknownHostException("Unable to resolve host \"$hostname\" via System or DoH")
        }
    }

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .dns(dohFallbackDns)
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    val api: MovieBoxApi = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(okHttp)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(MovieBoxApi::class.java)
}
