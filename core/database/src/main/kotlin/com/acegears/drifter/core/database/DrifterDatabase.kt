package com.acegears.drifter.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
        LyricsEntity::class,
        VideoStateEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class DrifterDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun userStateDao(): UserStateDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun videoStateDao(): VideoStateDao

    companion object {
        /** Version 2 adds the lyrics table. Existing data is untouched. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lyrics` (`track_id` INTEGER NOT NULL, `text` TEXT NOT NULL, " +
                        "`source` TEXT NOT NULL, `offset_ms` INTEGER NOT NULL, PRIMARY KEY(`track_id`))",
                )
            }
        }

        /** Version 3 adds what Drifter remembers about videos. Existing data is untouched. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `video_state` (`video_id` INTEGER NOT NULL, " +
                        "`position_ms` INTEGER NOT NULL, `duration_ms` INTEGER NOT NULL, " +
                        "`last_played_at` INTEGER NOT NULL, `completed` INTEGER NOT NULL, " +
                        "`favorite` INTEGER NOT NULL, `hidden` INTEGER NOT NULL, " +
                        "`subtitle_uri` TEXT NOT NULL, PRIMARY KEY(`video_id`))",
                )
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DrifterDatabase =
        Room.databaseBuilder(context, DrifterDatabase::class.java, "drifter.db")
            .addMigrations(DrifterDatabase.MIGRATION_1_2, DrifterDatabase.MIGRATION_2_3)
            .build()

    @Provides
    fun provideTrackDao(database: DrifterDatabase): TrackDao = database.trackDao()

    @Provides
    fun provideUserStateDao(database: DrifterDatabase): UserStateDao = database.userStateDao()

    @Provides
    fun providePlaylistDao(database: DrifterDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun provideLyricsDao(database: DrifterDatabase): LyricsDao = database.lyricsDao()

    @Provides
    fun provideVideoStateDao(database: DrifterDatabase): VideoStateDao = database.videoStateDao()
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
