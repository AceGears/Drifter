package com.acegears.drifter.media.export

import com.acegears.drifter.core.common.SoundCover
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundTags
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Puts a sound's details into a FLAC file Drifter has just written. The phone's encoder
 * hands its opening over in one of three ways and none has a place for details, so they go
 * in afterwards: the opening is read, a block of comments (and a cover picture's block) is put into it
 * ([SoundTagWriter.flacOpening]), and the file is written anew with the sound behind it
 * untouched. Only ever a file of Drifter's own making, in its working folder.
 */
internal object FlacDetails {
    /** An opening longer than this is no encoder's: a description, a few comments and padding are a few hundred bytes. */
    private const val MOST_OPENING = 1 shl 16

    fun write(file: File, tags: SoundTags, cover: SoundCover? = null) {
        if (SoundTagWriter.tidy(tags).isEmpty && cover == null) return
        // (The cover goes into the new opening; the old one that is read here has none of Drifter's.)
        val head = ByteArray(minOf(file.length(), MOST_OPENING.toLong()).toInt())
        FileInputStream(file).use { input ->
            var read = 0
            while (read < head.size) {
                val got = input.read(head, read, head.size - read)
                if (got < 0) break
                read += got
            }
        }
        val length = SoundTagWriter.flacOpeningLength(head)
        val opening = length?.let { SoundTagWriter.flacOpening(head.copyOf(it), tags, cover) }
        check(length != null && opening != null) { "The FLAC file's opening could not be read to put its details in" }
        val tagged = File(file.parentFile, file.name + ".details")
        try {
            BufferedOutputStream(FileOutputStream(tagged), 1 shl 16).use { out ->
                out.write(opening)
                FileInputStream(file).use { input ->
                    var skipped = 0L
                    while (skipped < length) {
                        val step = input.skip(length - skipped)
                        if (step <= 0) throw IOException("The FLAC file ended inside its opening")
                        skipped += step
                    }
                    input.copyTo(out, 1 shl 16)
                }
            }
            // One step, so that there is a whole file at every moment.
            if (!tagged.renameTo(file)) throw IOException("The FLAC file with its details could not take the place of the one without")
        } finally {
            tagged.delete()
        }
    }
}
