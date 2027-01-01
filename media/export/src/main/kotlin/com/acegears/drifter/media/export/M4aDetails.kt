package com.acegears.drifter.media.export

import com.acegears.drifter.core.common.Mp4Box
import com.acegears.drifter.core.common.Mp4Details
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundTags
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * Puts a sound's details into an M4A file Drifter has just written. The phone's own writer
 * of such files has no place for them, so they go in afterwards: the file's outermost boxes
 * are read, its index is given the details ([Mp4Details.index]), and the file is written
 * anew with the new index where the old one was and everything else as it is. Only ever a
 * file of Drifter's own making, in its working folder.
 *
 * A file laid out in a way this does not understand is left exactly as the writer made it,
 * and so is one whose new copy cannot be written: the sound matters more than its title.
 */
internal object M4aDetails {
    /** An index longer than this is not read into memory: half an hour of sound has one of a third of a megabyte. */
    private const val MOST_INDEX = 32L shl 20

    /** True when the file now carries [tags] (or there was nothing to say); false when it was left as it was. */
    fun write(file: File, tags: SoundTags): Boolean {
        if (SoundTagWriter.tidy(tags).isEmpty) return true
        return change(file) { index, soundFollows -> Mp4Details.index(index, tags, soundFollows) }
    }

    /**
     * Tells the file where its sound begins and ends ([Mp4Details.trimmed]): [skipFrames] the
     * encoder put before the sound, then [soundFrames] of it. True when the file now says so;
     * false when it was left as it was. Measured on every emulator before anything uses it.
     */
    fun trim(file: File, skipFrames: Int, soundFrames: Long, sampleRate: Int): Boolean =
        change(file) { index, soundFollows -> Mp4Details.trimmed(index, skipFrames, soundFrames, sampleRate, soundFollows) }

    /** Writes the file anew with its index as [how] makes it from the old one and whether sound lies behind it. */
    private fun change(file: File, how: (ByteArray, Boolean) -> ByteArray?): Boolean {
        val tagged = File(file.parentFile, file.name + ".details")
        return try {
            rewrite(file, tagged, how)
        } catch (_: IOException) {
            false
        } finally {
            tagged.delete()
        }
    }

    private fun rewrite(file: File, tagged: File, how: (ByteArray, Boolean) -> ByteArray?): Boolean {
        val length = file.length()
        val (place, index) = RandomAccessFile(file, "r").use { access ->
            val top = ArrayList<Mp4Box>()
            var at = 0L
            while (at < length) {
                val sixteen = ByteArray(minOf(16L, length - at).toInt())
                access.seek(at)
                access.readFully(sixteen)
                val box = Mp4Details.heading(sixteen, length - at, at) ?: return false
                top += box
                at += box.size
            }
            val plan = Mp4Details.plan(top) ?: return false
            if (plan.index.size > MOST_INDEX) return false
            val old = ByteArray(plan.index.size.toInt())
            access.seek(plan.index.at)
            access.readFully(old)
            plan.index to (how(old, plan.soundFollows) ?: return false)
        }
        BufferedOutputStream(FileOutputStream(tagged), 1 shl 16).use { out ->
            FileInputStream(file).use { input ->
                copy(input, out, place.at)
                out.write(index)
                var skipped = 0L
                while (skipped < place.size) {
                    val step = input.skip(place.size - skipped)
                    if (step <= 0) throw IOException("The M4A file ended inside its index")
                    skipped += step
                }
                input.copyTo(out, 1 shl 16)
            }
        }
        // One step, and the file without details is there until it has been taken.
        return tagged.renameTo(file)
    }

    private fun copy(input: InputStream, out: OutputStream, bytes: Long) {
        val buffer = ByteArray(1 shl 16)
        var left = bytes
        while (left > 0) {
            val got = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (got < 0) throw IOException("The M4A file ended before its index")
            out.write(buffer, 0, got)
            left -= got
        }
    }
}
