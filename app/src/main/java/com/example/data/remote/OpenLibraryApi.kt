package com.example.data.remote

import com.example.data.local.Book
import com.example.domain.model.OpenLibraryCandidate
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class OpenLibrarySearchResponse(
  @Json(name = "numFound") val numFound: Int = 0,
  @Json(name = "docs") val docs: List<OpenLibraryDocDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OpenLibraryDocDto(
  @Json(name = "key") val key: String? = null,
  @Json(name = "title") val title: String? = null,
  @Json(name = "author_name") val authorName: List<String>? = null,
  @Json(name = "publisher") val publisher: List<String>? = null,
  @Json(name = "number_of_pages_median") val pagesMedian: Int? = null,
  @Json(name = "first_publish_year") val firstPublishYear: Int? = null,
  @Json(name = "isbn") val isbn: List<String>? = null,
  @Json(name = "cover_i") val coverId: Long? = null,
  @Json(name = "edition_key") val editionKeys: List<String>? = null,
)

@JsonClass(generateAdapter = true)
data class OpenLibraryEditionDto(
  @Json(name = "title") val title: String? = null,
  @Json(name = "table_of_contents") val tableOfContents: List<OpenLibraryTocEntryDto>? = null,
  @Json(name = "works") val works: List<OpenLibraryRefDto>? = null,
)

@JsonClass(generateAdapter = true)
data class OpenLibraryTocEntryDto(
  @Json(name = "title") val title: String? = null,
  @Json(name = "label") val label: String? = null,
)

@JsonClass(generateAdapter = true)
data class OpenLibraryRefDto(
  @Json(name = "key") val key: String? = null,
)

interface OpenLibraryApi {
  @GET("search.json")
  suspend fun searchBooks(
    @Query("q") query: String,
    @Query("limit") limit: Int = 25,
    @Query("fields")
    fields: String =
      "key,title,author_name,publisher,number_of_pages_median,first_publish_year,isbn,cover_i,edition_key",
  ): OpenLibrarySearchResponse

  @GET("isbn/{isbn}.json")
  suspend fun getEditionByIsbn(@Path("isbn") isbn: String): OpenLibraryEditionDto

  @GET("books/{editionKey}.json")
  suspend fun getEditionByKey(@Path("editionKey") editionKey: String): OpenLibraryEditionDto

  @GET("works/{workKey}/editions.json")
  suspend fun getWorkEditions(
    @Path("workKey") workKey: String,
    @Query("limit") limit: Int = 8,
  ): OpenLibraryEditionsResponse
}

@JsonClass(generateAdapter = true)
data class OpenLibraryEditionsResponse(
  @Json(name = "entries") val entries: List<OpenLibraryEditionDto> = emptyList(),
)

object OpenLibraryMapper {
  fun buildSearchQuery(title: String, author: String): String {
    val cleanTitle = title.trim()
    val cleanAuthor = author.trim()
    return if (cleanAuthor.isNotEmpty()) "$cleanTitle $cleanAuthor" else cleanTitle
  }

  fun toCandidate(dto: OpenLibraryDocDto): OpenLibraryCandidate? {
    val title = dto.title?.trim().orEmpty()
    if (title.isEmpty()) return null
    val coverUrl =
      dto.coverId?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }.orEmpty()
    val preferredIsbn =
      dto.isbn?.firstOrNull { it.length == 13 } ?: dto.isbn?.firstOrNull().orEmpty()
    return OpenLibraryCandidate(
      key = dto.key ?: "$title-${dto.firstPublishYear ?: 0}",
      title = title.take(Book.MAX_TITLE),
      author = dto.authorName?.joinToString(", ")?.trim().orEmpty().take(Book.MAX_AUTHOR),
      publisher =
        dto.publisher?.firstOrNull()?.trim().takeUnless { it.isNullOrBlank() }?.take(Book.MAX_PUBLISHER)
          ?: Book.DEFAULT_PUBLISHER,
      pages = dto.pagesMedian?.takeIf { it > 0 },
      year = dto.firstPublishYear?.takeIf { it > 0 },
      isbn = preferredIsbn.take(Book.MAX_ISBN),
      coverUrl = coverUrl,
    )
  }

  fun extractTocTitles(edition: OpenLibraryEditionDto?): List<String> {
    if (edition?.tableOfContents.isNullOrEmpty()) return emptyList()
    return edition.tableOfContents.mapNotNull { entry ->
      val title = entry.title?.trim().orEmpty()
      val label = entry.label?.trim().orEmpty()
      when {
        label.isNotEmpty() && title.isNotEmpty() && !title.startsWith(label, ignoreCase = true) ->
          "$label: $title"
        title.isNotEmpty() -> title
        label.isNotEmpty() -> label
        else -> null
      }
    }
  }
}

object OpenLibraryClient {
  private const val BASE_URL = "https://openlibrary.org/"

  fun create(): OpenLibraryApi {
    val okHttp =
      OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    return Retrofit.Builder()
      .baseUrl(BASE_URL)
      .client(okHttp)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(OpenLibraryApi::class.java)
  }
}
