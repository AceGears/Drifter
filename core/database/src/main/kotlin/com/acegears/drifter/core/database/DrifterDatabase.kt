package com.acegears.drifter.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.acegears.drifter.core.common.SortKeys
import com.acegears.drifter.core.common.TrackArtwork
import com.acegears.drifter.core.common.TrackEdit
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
        ExportEntity::class,
        VideoPlaylistEntity::class,
        VideoPlaylistItemEntity::class,
        TrackEditEntity::class,
        AlbumEditEntity::class,
        BookmarkEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class DrifterDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun userStateDao(): UserStateDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun videoStateDao(): VideoStateDao
    abstract fun exportDao(): ExportDao
    abstract fun videoPlaylistDao(): VideoPlaylistDao
    abstract fun trackEditDao(): TrackEditDao
    abstract fun bookmarkDao(): BookmarkDao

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

        /** Version 4 adds the export history. Existing data is untouched. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `exports` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, `kind` TEXT NOT NULL, `project_json` TEXT NOT NULL, " +
                        "`destination_uri` TEXT NOT NULL, `status` TEXT NOT NULL, `message` TEXT NOT NULL, " +
                        "`output_uri` TEXT NOT NULL, `output_name` TEXT NOT NULL, `size_bytes` INTEGER NOT NULL, " +
                        "`duration_ms` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `finished_at` INTEGER NOT NULL)",
                )
            }
        }

        /**
         * Version 5 adds video playlists and, to what is remembered about a video, the timing
         * of its subtitle file. Existing rows are untouched; their timing is "no delay".
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `video_playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `video_playlist_items` (`playlist_id` INTEGER NOT NULL, " +
                        "`video_id` INTEGER NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`playlist_id`, `video_id`))",
                )
                db.execSQL("ALTER TABLE `video_state` ADD COLUMN `subtitle_delay_ms` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Version 6 adds the details of tracks the user edited. Existing data is untouched. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `track_edits` (`track_id` INTEGER NOT NULL, `title` TEXT, `artist` TEXT, " +
                        "`album_artist` TEXT, `genre` TEXT, `year` INTEGER, `track_number` INTEGER, PRIMARY KEY(`track_id`))",
                )
            }
        }

        /** Version 7 adds the names the user gave to albums. Existing data is untouched. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `album_edits` (`album_id` INTEGER NOT NULL, `title` TEXT NOT NULL, PRIMARY KEY(`album_id`))")
            }
        }

        /** Version 8 adds the places in tracks the listener asked to keep. Existing data is untouched. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `track_bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`track_id` INTEGER NOT NULL, `position_ms` INTEGER NOT NULL, `label` TEXT NOT NULL, `created_at` INTEGER NOT NULL)",
                )
            }
        }

        /** Every migration, in order: what a database builder is given. */
        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DrifterDatabase =
        Room.databaseBuilder(context, DrifterDatabase::class.java, "drifter.db")
            .addMigrations(*DrifterDatabase.MIGRATIONS)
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

    @Provides
    fun provideExportDao(database: DrifterDatabase): ExportDao = database.exportDao()

    @Provides
    fun provideTrackEditDao(database: DrifterDatabase): TrackEditDao = database.trackEditDao()

    @Provides
    fun provideBookmarkDao(database: DrifterDatabase): BookmarkDao = database.bookmarkDao()

    @Provides
    fun provideVideoPlaylistDao(database: DrifterDatabase): VideoPlaylistDao = database.videoPlaylistDao()
}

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
    // The cover in the track's own file; its album's picture stands behind it (TrackArtwork).
    artworkUri = TrackArtwork.ofTrack(albumId, id),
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

fun TrackEditEntity.toModel(): TrackEdit = TrackEdit(title, artist, albumArtist, genre, year, trackNumber)

fun TrackEdit.toEntity(trackId: Long): TrackEditEntity = TrackEditEntity(trackId, title, artist, albumArtist, genre, year, trackNumber)

fun albumArtUri(albumId: Long): String = TrackArtwork.ofAlbum(albumId)
