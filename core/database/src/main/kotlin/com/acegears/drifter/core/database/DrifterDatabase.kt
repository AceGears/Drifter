package com.acegears.drifter.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.acegears.drifter.core.common.SortKeys
import com.acegears.drifter.core.model.Track
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        TrackEntity::class,
        FavoriteEntity::class,
        HiddenTrackEntity::class,
        PlayStatEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        SearchHistoryEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class DrifterDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun userStateDao(): UserStateDao
    abstract fun playlistDao(): PlaylistDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DrifterDatabase =
        Room.databaseBuilder(context, DrifterDatabase::class.java, "drifter.db").build()

    @Provides
    fun provideTrackDao(database: DrifterDatabase): TrackDao = database.trackDao()

    @Provides
    fun provideUserStateDao(database: DrifterDatabase): UserStateDao = database.userStateDao()

    @Provides
    fun providePlaylistDao(database: DrifterDatabase): PlaylistDao = database.playlistDao()
}

private const val ALBUM_ART_BASE = "content://media/external/audio/albumart/"

fun TrackEntity.toModel(): Track = Track(
    id = id,
    uri = uri,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    genre = genre,
    composer = composer,
    albumId = albumId,
    durationMs = durationMs,
    trackNumber = trackNumber,
    discNumber = discNumber,
    year = year,
    sizeBytes = sizeBytes,
    mimeType = mimeType,
    folderPath = folderPath,
    fileName = fileName,
    dateAddedSec = dateAddedSec,
    dateModifiedSec = dateModifiedSec,
    bitrate = bitrate,
    artworkUri = albumArtUri(albumId),
)

fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    uri = uri,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    genre = genre,
    composer = composer,
    albumId = albumId,
    durationMs = durationMs,
    trackNumber = trackNumber,
    discNumber = discNumber,
    year = year,
    sizeBytes = sizeBytes,
    mimeType = mimeType,
    folderPath = folderPath,
    fileName = fileName,
    dateAddedSec = dateAddedSec,
    dateModifiedSec = dateModifiedSec,
    bitrate = bitrate,
    sortTitle = SortKeys.sortKey(title.ifBlank { fileName }),
)

fun albumArtUri(albumId: Long): String = if (albumId > 0) ALBUM_ART_BASE + albumId else ""
