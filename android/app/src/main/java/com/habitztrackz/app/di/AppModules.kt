package com.habitztrackz.app.di

import android.content.Context
import androidx.room.Room
import com.habitztrackz.app.BuildConfig
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.remote.AssistantApi
import com.habitztrackz.app.data.remote.SocialChallengeApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModules {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): HabitzDatabase {
        return Room.databaseBuilder(
            context,
            HabitzDatabase::class.java,
            HabitzDatabase.DATABASE_NAME
        )
            .addMigrations(*HabitzDatabase.ALL_MIGRATIONS)
            .build()
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)

        if (BuildConfig.DEBUG) {
            // BASIC logs method + URL only (no headers, so participant tokens are never logged). Debug builds only.
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
                redactHeader(com.habitztrackz.app.data.remote.PARTICIPANT_TOKEN_HEADER)
            }
            builder.addInterceptor(logging)
        }
        return builder.build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, json: Json): Retrofit {
        val contentType = "application/json".toMediaType()
        return Retrofit.Builder()
            // When no server is configured the repository refuses calls before any request is made;
            // the reserved ".invalid" host guarantees nothing could ever be sent anyway.
            .baseUrl(BuildConfig.SOCIAL_API_BASE_URL.ifBlank { "https://social-api-not-configured.invalid/" })
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
    }

    @Provides
    @Singleton
    fun provideSocialChallengeApi(retrofit: Retrofit): SocialChallengeApi =
        retrofit.create(SocialChallengeApi::class.java)

    /** The assistant may wait for a free-tier server to wake up and for the AI model, so it gets longer timeouts. */
    @Provides
    @Singleton
    fun provideAssistantApi(retrofit: Retrofit, okHttpClient: OkHttpClient): AssistantApi =
        retrofit.newBuilder()
            .client(
                okHttpClient.newBuilder()
                    .readTimeout(100, TimeUnit.SECONDS)
                    .callTimeout(120, TimeUnit.SECONDS)
                    .build()
            )
            .build()
            .create(AssistantApi::class.java)
}
