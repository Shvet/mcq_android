package com.onegoal.mcq.data.ai

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException

/** Why an AI Q/A or credits call failed, in terms the screens can act on. */
sealed interface AiError {
    data object Network : AiError
    data object NeedsLogin : AiError
    data class NoCredits(val balance: BalanceDto?) : AiError
    data class PurchasePending(val message: String?) : AiError
    data object ImageUnreadable : AiError
    data object ImageTooLarge : AiError
    data class Message(val message: String?) : AiError
}

sealed interface AiResult<out T> {
    data class Ok<T>(val value: T) : AiResult<T>
    data class Failed(val error: AiError) : AiResult<Nothing>
}

/** AI Q/A, login and credits calls. [packageName] is the app's applicationId, as for the rest of the API. */
class AiRepository(
    private val api: AiApi,
    private val session: AuthSession,
    private val json: Json,
    private val packageName: String,
    private val images: AskImageEncoder,
) {
    val user = session.user

    suspend fun login(email: String, password: String): AiResult<AuthUserDto> = call {
        api.login(email.trim(), password).let { saveLogin(it) }
    }

    suspend fun register(name: String, email: String, phone: String, password: String): AiResult<AuthUserDto> = call {
        api.register(name.trim(), email.trim(), phone.trim(), password).let { saveLogin(it) }
    }

    suspend fun logout() {
        runCatching { api.logout() }
        session.clear()
    }

    suspend fun subjects(): AiResult<List<AiSubjectDto>> = call { api.subjects(packageName).data.orEmpty() }

    suspend fun balance(): AiResult<BalanceDto> = call { api.balance().data ?: BalanceDto() }

    suspend fun history(subjectId: Long): AiResult<List<AiAnswerDto>> = call { api.history(subjectId).data.orEmpty() }

    /**
     * Returns the AI's question and answer plus the balance left afterwards. [image] is a photo of
     * the question (gallery or camera); it is shrunk to a JPEG before upload.
     */
    suspend fun ask(subjectId: Long, question: String?, image: Uri? = null): AiResult<AskResponse> {
        val text = question?.trim()?.takeIf { it.isNotEmpty() }
        if (image == null) return call { api.ask(subjectId, packageName, text) }

        val jpeg = try {
            images.encode(image)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return AiResult.Failed(AiError.ImageUnreadable)

        val plain = "text/plain".toMediaType()
        return call {
            api.askWithImage(
                subjectId = subjectId.toString().toRequestBody(plain),
                packageName = packageName.toRequestBody(plain),
                question = text?.toRequestBody(plain),
                image = MultipartBody.Part.createFormData("image", "question.jpg", jpeg.toRequestBody("image/jpeg".toMediaType())),
            )
        }
    }

    suspend fun creditPackages(): AiResult<List<CreditPackageDto>> = call { api.creditPackages(packageName).data.orEmpty() }

    suspend fun verifyPurchase(productId: String, purchaseToken: String): AiResult<VerifyResponse> = call {
        api.verifyPurchase(productId, purchaseToken, packageName)
    }

    private suspend fun saveLogin(response: AuthResponse): AuthUserDto {
        val token = response.token ?: throw IllegalStateException(response.message)
        val user = response.user ?: throw IllegalStateException(response.message)
        session.save(token, user)
        return user
    }

    private suspend fun <T> call(block: suspend () -> T): AiResult<T> = try {
        AiResult.Ok(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        AiResult.Failed(e.toAiError())
    } catch (e: IOException) {
        AiResult.Failed(AiError.Network)
    } catch (e: Exception) {
        AiResult.Failed(AiError.Message(e.message))
    }

    private fun HttpException.toAiError(): AiError {
        val body = response()?.errorBody()?.string()
        val error = body?.let { runCatching { json.decodeFromString(ApiErrorDto.serializer(), it) }.getOrNull() }
        return when {
            code() == 401 && error?.message?.contains("Invalid email", ignoreCase = true) != true -> AiError.NeedsLogin
            code() == 402 || error?.code == "no_credits" -> AiError.NoCredits(error?.balance)
            code() == 413 -> AiError.ImageTooLarge
            // Laravel validation: show the first field message.
            code() == 422 && error?.errors != null -> AiError.Message(error.errors.values.firstOrNull()?.firstOrNull() ?: error.message)
            else -> AiError.Message(error?.message)
        }
    }
}
