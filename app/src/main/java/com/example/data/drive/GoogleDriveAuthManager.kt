package com.example.data.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface DriveAuthResult {
  data class Authorized(val accessToken: String) : DriveAuthResult
  data class NeedsConsent(val intentSender: IntentSender) : DriveAuthResult
  data class Error(val message: String, val cause: Throwable? = null) : DriveAuthResult
}

/**
 * Manages least-privilege OAuth authorization for Google Drive's hidden appDataFolder
 * using Google Play Services AuthorizationClient. Short-lived access tokens are kept
 * exclusively in memory and never persisted to disk or logged.
 */
class GoogleDriveAuthManager {

  @Volatile
  private var lastAccessToken: String? = null

  suspend fun requestDriveAccess(activity: Activity): DriveAuthResult {
    return try {
      val request =
        AuthorizationRequest.builder()
          .setRequestedScopes(listOf(Scope(DRIVE_APPDATA_SCOPE)))
          .build()
      val result = Identity.getAuthorizationClient(activity).authorize(request).await()
      val pending = result.pendingIntent
      if (result.hasResolution() && pending != null) {
        DriveAuthResult.NeedsConsent(pending.intentSender)
      } else {
        val token = result.accessToken
        if (!token.isNullOrBlank()) {
          lastAccessToken = token
          DriveAuthResult.Authorized(token)
        } else {
          DriveAuthResult.Error("No se obtuvo autorización de acceso para Google Drive.")
        }
      }
    } catch (e: ApiException) {
      DriveAuthResult.Error(formatGoogleAuthError(e.statusCode, e.localizedMessage), e)
    } catch (e: Exception) {
      DriveAuthResult.Error(
        e.localizedMessage ?: "No se pudo conectar con Google Play Services.",
        e,
      )
    }
  }

  fun parseConsentResult(
    context: Context,
    resultCode: Int,
    resultData: Intent?,
  ): DriveAuthResult {
    if (resultData == null && resultCode != Activity.RESULT_OK) {
      return DriveAuthResult.Error(
        "No se completó el permiso de Google (código de resultado $resultCode). Si el diálogo se cerró al elegir tu cuenta, registra en Google Cloud Console un cliente OAuth Android para com.biblioteca.uliesis con la huella SHA-1 de este APK y verifica Usuarios de prueba."
      )
    }
    return try {
      val result =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(resultData)
      val token = result.accessToken
      if (resultCode == Activity.RESULT_OK && !token.isNullOrBlank()) {
        lastAccessToken = token
        DriveAuthResult.Authorized(token)
      } else {
        DriveAuthResult.Error(
          "Autorización de Google Drive incompleta (código de resultado $resultCode). Verifica el cliente OAuth Android (paquete com.biblioteca.uliesis y SHA-1 del APK) en Google Cloud Console."
        )
      }
    } catch (e: ApiException) {
      DriveAuthResult.Error(formatGoogleAuthError(e.statusCode, e.localizedMessage), e)
    } catch (e: Exception) {
      DriveAuthResult.Error(
        e.localizedMessage ?: "Error al procesar la respuesta de Google.",
        e,
      )
    }
  }

  suspend fun clearCachedToken(context: Context) {
    val tokenToClear = lastAccessToken
    lastAccessToken = null
    if (!tokenToClear.isNullOrBlank()) {
      withContext(Dispatchers.IO) {
        runCatching {
          GoogleAuthUtil.clearToken(context, tokenToClear)
        }
      }
    }
  }

  companion object {
    const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val SIGN_IN_FAILED_CODE = 12500
    private const val SIGN_IN_CANCELLED_CODE = 12501

    internal fun formatGoogleAuthError(statusCode: Int, rawMessage: String?): String =
      when (statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR, SIGN_IN_FAILED_CODE ->
          "Google rechazó la autorización (código $statusCode). Verifica en Google Cloud Console que exista un cliente OAuth Android para com.biblioteca.uliesis con la huella SHA-1 de este APK, que Google Drive API esté habilitada y que tu correo esté en Usuarios de prueba."
        CommonStatusCodes.CANCELED, SIGN_IN_CANCELLED_CODE ->
          "La autorización con Google se canceló (código $statusCode). Si ocurrió justo tras elegir tu cuenta, revisa el cliente OAuth Android (com.biblioteca.uliesis + SHA-1 del APK) y Usuarios de prueba en Google Cloud Console."
        CommonStatusCodes.NETWORK_ERROR ->
          "Error de red al conectar con Google (código 7). Verifica tu conexión e inténtalo de nuevo."
        CommonStatusCodes.API_NOT_CONNECTED, 2 ->
          "Google Play Services no está disponible o necesita actualización (código $statusCode)."
        else -> {
          val detail = rawMessage?.take(140)?.takeIf { it.isNotBlank() } ?: "sin detalle"
          "Error de autorización de Google (código $statusCode): $detail"
        }
      }
  }
}
