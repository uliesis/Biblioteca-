package com.example.data.drive

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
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
      DriveAuthResult.Error(e.localizedMessage ?: "Error de autorización de Google (${e.statusCode})", e)
    } catch (e: Exception) {
      DriveAuthResult.Error(e.localizedMessage ?: "No se pudo conectar con Google Play Services", e)
    }
  }

  fun parseConsentResult(context: Context, resultData: Intent?): DriveAuthResult {
    return try {
      val result =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(resultData)
      val token = result.accessToken
      if (!token.isNullOrBlank()) {
        lastAccessToken = token
        DriveAuthResult.Authorized(token)
      } else {
        DriveAuthResult.Error("Autorización de Google Drive cancelada o incompleta.")
      }
    } catch (e: ApiException) {
      DriveAuthResult.Error(e.localizedMessage ?: "Error al completar el permiso (${e.statusCode})", e)
    } catch (e: Exception) {
      DriveAuthResult.Error(e.localizedMessage ?: "Error al procesar la respuesta de Google", e)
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
  }
}
