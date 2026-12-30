package com.example.data.drive

import com.squareup.moshi.Moshi
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

class DriveUnauthorizedException(message: String) : IOException(message)

class DriveApiException(val statusCode: Int, message: String) : IOException(message)

/**
 * Minimal, secure Google Drive REST v3 client scoped exclusively to the hidden appDataFolder.
 * Uses a dedicated OkHttpClient without header/body logging so OAuth bearer tokens are never
 * written to logs, and streams EPUB uploads/downloads directly from/to disk with strict size caps.
 */
class GoogleDriveAppDataClient(
  private val moshi: Moshi = Moshi.Builder().build(),
  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(25, TimeUnit.SECONDS)
      .readTimeout(90, TimeUnit.SECONDS)
      .writeTimeout(120, TimeUnit.SECONDS)
      .build(),
) {

  private val listAdapter = moshi.adapter(DriveFilesListResponse::class.java)
  private val createMetadataAdapter = moshi.adapter(DriveFileCreateMetadata::class.java)
  private val fileIdAdapter = moshi.adapter(DriveFileIdResponse::class.java)

  suspend fun listAppDataFiles(accessToken: String): List<DriveFileEntry> =
    withContext(Dispatchers.IO) {
      val collected = mutableListOf<DriveFileEntry>()
      var pageToken: String? = null
      var guard = 0
      do {
        guard++
        val urlBuilder =
          "$DRIVE_API_BASE/files".toHttpUrl().newBuilder()
            .addQueryParameter("spaces", APP_DATA_SPACE)
            .addQueryParameter("fields", "nextPageToken,files(id,name,size,modifiedTime)")
            .addQueryParameter("pageSize", "1000")
        if (!pageToken.isNullOrBlank()) {
          urlBuilder.addQueryParameter("pageToken", pageToken)
        }
        val req =
          Request.Builder()
            .url(urlBuilder.build())
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
          ensureSuccess(resp.code, resp.message)
          val bodyStr = resp.body?.string().orEmpty()
          val parsed = listAdapter.fromJson(bodyStr)
          if (parsed != null) {
            collected += parsed.files
            pageToken = parsed.nextPageToken
          } else {
            pageToken = null
          }
        }
      } while (!pageToken.isNullOrBlank() && guard < 20)
      collected
    }

  suspend fun downloadJsonText(
    accessToken: String,
    fileId: String,
    maxBytes: Long = MAX_SNAPSHOT_BYTES,
  ): String =
    withContext(Dispatchers.IO) {
      val url =
        "$DRIVE_API_BASE/files".toHttpUrl().newBuilder()
          .addPathSegment(fileId)
          .addQueryParameter("alt", "media")
          .build()
      val req =
        Request.Builder()
          .url(url)
          .header("Authorization", "Bearer $accessToken")
          .get()
          .build()
      httpClient.newCall(req).execute().use { resp ->
        ensureSuccess(resp.code, resp.message)
        val input = resp.body?.byteStream() ?: throw IOException("Empty Drive response body")
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          total += read
          if (total > maxBytes) {
            throw IOException("Drive snapshot exceeds safety size limit")
          }
          out.write(buf, 0, read)
        }
        out.toString(Charsets.UTF_8.name())
      }
    }

  suspend fun uploadJsonFile(
    accessToken: String,
    fileName: String,
    jsonContent: String,
    existingFileId: String?,
  ): String =
    withContext(Dispatchers.IO) {
      if (!existingFileId.isNullOrBlank()) {
        val url =
          "$DRIVE_UPLOAD_BASE/files".toHttpUrl().newBuilder()
            .addPathSegment(existingFileId)
            .addQueryParameter("uploadType", "media")
            .addQueryParameter("fields", "id")
            .build()
        val req =
          Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .patch(jsonContent.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        httpClient.newCall(req).execute().use { resp ->
          ensureSuccess(resp.code, resp.message)
          val parsed = fileIdAdapter.fromJson(resp.body?.string().orEmpty())
          parsed?.id ?: existingFileId
        }
      } else {
        val boundary = "bibliteca_boundary_${UUID.randomUUID().toString().replace("-", "")}"
        val metadataJson =
          createMetadataAdapter.toJson(
            DriveFileCreateMetadata(name = fileName, parents = listOf(APP_DATA_SPACE))
          )
        val multipartPayload =
          buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadataJson).append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(jsonContent).append("\r\n")
            append("--").append(boundary).append("--\r\n")
          }
        val url =
          "$DRIVE_UPLOAD_BASE/files".toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", "id")
            .build()
        val req =
          Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .post(multipartPayload.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { resp ->
          ensureSuccess(resp.code, resp.message)
          val parsed = fileIdAdapter.fromJson(resp.body?.string().orEmpty())
          parsed?.id ?: throw IOException("Drive upload did not return file ID")
        }
      }
    }

  /**
   * Streams a binary EPUB file directly from disk into appDataFolder using Drive API v3
   * resumable upload so large illustrated EPUBs never blow up heap memory.
   */
  suspend fun uploadBinaryFileResumable(
    accessToken: String,
    fileName: String,
    mimeType: String,
    file: File,
  ): String =
    withContext(Dispatchers.IO) {
      if (!file.exists() || !file.isFile) {
        throw IOException("Local EPUB file missing: ${file.name}")
      }
      if (file.length() > MAX_EPUB_BYTES) {
        throw IOException("EPUB exceeds maximum sync size (${MAX_EPUB_BYTES / (1024 * 1024)} MB)")
      }
      val metadataJson =
        createMetadataAdapter.toJson(
          DriveFileCreateMetadata(name = fileName, parents = listOf(APP_DATA_SPACE))
        )
      val initUrl =
        "$DRIVE_UPLOAD_BASE/files".toHttpUrl().newBuilder()
          .addQueryParameter("uploadType", "resumable")
          .addQueryParameter("fields", "id")
          .build()
      val initReq =
        Request.Builder()
          .url(initUrl)
          .header("Authorization", "Bearer $accessToken")
          .header("X-Upload-Content-Type", mimeType)
          .header("X-Upload-Content-Length", file.length().toString())
          .post(metadataJson.toRequestBody(JSON_MEDIA_TYPE))
          .build()

      val uploadSessionUrl =
        httpClient.newCall(initReq).execute().use { resp ->
          ensureSuccess(resp.code, resp.message)
          resp.header("Location") ?: throw IOException("Drive resumable session missing Location header")
        }

      val parsedUploadUrl = uploadSessionUrl.toHttpUrl()
      if (parsedUploadUrl.scheme != "https" || parsedUploadUrl.host != ALLOWED_DRIVE_HOST) {
        throw IOException("Unexpected Drive upload endpoint host")
      }

      val putReq =
        Request.Builder()
          .url(parsedUploadUrl)
          .header("Authorization", "Bearer $accessToken")
          .put(file.asRequestBody(mimeType.toMediaType()))
          .build()

      httpClient.newCall(putReq).execute().use { resp ->
        ensureSuccess(resp.code, resp.message)
        val parsed = fileIdAdapter.fromJson(resp.body?.string().orEmpty())
        parsed?.id ?: throw IOException("Drive binary upload did not return file ID")
      }
    }

  /**
   * Streams a binary EPUB from Drive appDataFolder into [destinationTempFile] with a strict byte cap.
   */
  suspend fun downloadBinaryFile(
    accessToken: String,
    fileId: String,
    destinationTempFile: File,
    maxBytes: Long = MAX_EPUB_BYTES,
  ) =
    withContext(Dispatchers.IO) {
      val url =
        "$DRIVE_API_BASE/files".toHttpUrl().newBuilder()
          .addPathSegment(fileId)
          .addQueryParameter("alt", "media")
          .build()
      val req =
        Request.Builder()
          .url(url)
          .header("Authorization", "Bearer $accessToken")
          .get()
          .build()
      httpClient.newCall(req).execute().use { resp ->
        ensureSuccess(resp.code, resp.message)
        val input = resp.body?.byteStream() ?: throw IOException("Empty Drive media stream")
        try {
          FileOutputStream(destinationTempFile).use { output ->
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
              val read = input.read(buf)
              if (read <= 0) break
              total += read
              if (total > maxBytes) {
                throw IOException("Remote EPUB exceeds safety size limit")
              }
              output.write(buf, 0, read)
            }
            output.flush()
          }
        } catch (e: Exception) {
          destinationTempFile.delete()
          throw e
        }
      }
    }

  private fun ensureSuccess(code: Int, message: String) {
    if (code == 401) {
      throw DriveUnauthorizedException("Google Drive authorization expired (HTTP 401)")
    }
    if (code !in 200..299) {
      throw DriveApiException(code, "Google Drive API error (HTTP $code): $message")
    }
  }

  companion object {
    private const val ALLOWED_DRIVE_HOST = "www.googleapis.com"
    private const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
    private const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
    private const val APP_DATA_SPACE = "appDataFolder"
    private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
    const val MAX_SNAPSHOT_BYTES = 15L * 1024L * 1024L
    const val MAX_EPUB_BYTES = 150L * 1024L * 1024L
  }
}
