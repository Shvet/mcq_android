package com.onegoal.mcq.data.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

/**
 * AI Q/A and credit endpoints of the Laravel backend (routes/api.php). Calls marked "login" need
 * the JWT, which [AuthSession.interceptor] adds; errors come back as HttpException.
 */
interface AiApi {
    @FormUrlEncoded
    @POST("api/login")
    suspend fun login(@Field("email") email: String, @Field("password") password: String): AuthResponse

    @FormUrlEncoded
    @POST("api/register")
    suspend fun register(
        @Field("name") name: String,
        @Field("email") email: String,
        @Field("phone") phone: String,
        @Field("password") password: String,
    ): AuthResponse

    /** Login. */
    @POST("api/logout")
    suspend fun logout(): BasicResponse

    @GET("api/ai-subjects")
    suspend fun subjects(@Query("package_name") packageName: String): DataResponse<List<AiSubjectDto>>

    /** Login. Without [question] the AI writes a new question for the subject and answers it. */
    @FormUrlEncoded
    @POST("api/ask")
    suspend fun ask(
        @Field("subject_id") subjectId: Long,
        @Field("package_name") packageName: String,
        @Field("question") question: String? = null,
    ): AskResponse

    /** Login. Same as [ask] with a photo of the question ("image" part), which the AI reads. */
    @Multipart
    @POST("api/ask")
    suspend fun askWithImage(
        @Part("subject_id") subjectId: RequestBody,
        @Part("package_name") packageName: RequestBody,
        @Part("question") question: RequestBody?,
        @Part image: MultipartBody.Part,
    ): AskResponse

    /** Login. */
    @GET("api/ask/history")
    suspend fun history(@Query("subject_id") subjectId: Long, @Query("page") page: Int = 1): DataResponse<List<AiAnswerDto>>

    /** Login. */
    @GET("api/credits/balance")
    suspend fun balance(): DataResponse<BalanceDto>

    /** Credit packs entered in admin; their product ids are queried from Play Billing at runtime. */
    @GET("api/credit-packages")
    suspend fun creditPackages(@Query("package_name") packageName: String): DataResponse<List<CreditPackageDto>>

    /** Login. The backend checks the token with Google Play, adds credits once and consumes the purchase. */
    @FormUrlEncoded
    @POST("api/credits/google/verify")
    suspend fun verifyPurchase(
        @Field("product_id") productId: String,
        @Field("purchase_token") purchaseToken: String,
        @Field("package_name") packageName: String,
    ): VerifyResponse
}

@Serializable
data class BasicResponse(val status: Boolean = false, val message: String? = null)

@Serializable
data class DataResponse<T>(val status: Boolean = false, val message: String? = null, val data: T? = null)

@Serializable
data class AuthUserDto(val id: Long, val name: String? = null, val email: String? = null, val phone: String? = null)

@Serializable
data class AuthResponse(
    val status: Boolean = false,
    val message: String? = null,
    val token: String? = null,
    val user: AuthUserDto? = null,
)

@Serializable
data class AiSubjectDto(val id: Long, val name: String, val description: String? = null)

@Serializable
data class AiAnswerDto(
    val id: Long,
    @SerialName("subject_id") val subjectId: Long? = null,
    @SerialName("subject_name") val subjectName: String? = null,
    val question: String = "",
    /** The student's attached photo, if any. */
    @SerialName("image_url") val imageUrl: String? = null,
    val answer: String? = null,
    @SerialName("is_free") val isFree: Boolean = false,
)

@Serializable
data class BalanceDto(
    @SerialName("free_limit") val freeLimit: Int = 0,
    @SerialName("free_left") val freeLeft: Int = 0,
    @SerialName("credits_left") val creditsLeft: Int = 0,
    @SerialName("credits_per_question") val creditsPerQuestion: Int = 1,
    @SerialName("total_left") val totalLeft: Int = 0,
)

@Serializable
data class AskResponse(
    val status: Boolean = false,
    val message: String? = null,
    val code: String? = null,
    val data: AiAnswerDto? = null,
    val balance: BalanceDto? = null,
)

@Serializable
data class CreditPackageDto(
    val id: Long,
    @SerialName("product_id") val productId: String,
    val name: String,
    val description: String? = null,
    val credits: Int,
)

@Serializable
data class VerifyResponse(
    val status: Boolean = false,
    val message: String? = null,
    val code: String? = null,
    val credits: Int? = null,
    val consumed: Boolean = false,
    val balance: BalanceDto? = null,
)

/** Error body of a failed call: { status, message, code, errors, balance }. */
@Serializable
data class ApiErrorDto(
    val message: String? = null,
    val code: String? = null,
    val errors: Map<String, List<String>>? = null,
    val balance: BalanceDto? = null,
)
