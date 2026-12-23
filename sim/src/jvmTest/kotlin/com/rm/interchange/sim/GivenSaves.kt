package com.rm.interchange.sim

import java.io.File
import org.junit.Assume.assumeTrue
import kotlin.test.assertTrue

/** The save format of 0.17.0. */
internal const val SAVE_0_17 = 76

/**
 * For tests on real saves: the files -P[property] names, saves or folders of them with commas between. Without it the
 * test shows as skipped; with it naming nothing that's there, it fails.
 */
internal fun givenSaves(property: String = "interchange.oldSaves"): List<File> {
    val given = System.getProperty(property)
    assumeTrue("Skipped: name saves with -P$property=", given != null)
    val files = given!!.split(',').flatMap { path ->
        val at = File(path.trim())
        assertTrue(at.exists(), "$at isn't there")
        if (at.isDirectory) at.walk().filter { it.extension == "ichg" }.sorted().toList() else listOf(at)
    }
    assertTrue(files.isNotEmpty(), "no saves in $given")
    return files
}

/** The version of the format [bytes] were saved in. */
internal fun savedVersion(bytes: ByteArray): Int = ByteReader(bytes).run { repeat(4) { byte() }; int() }
