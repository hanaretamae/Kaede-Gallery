package com.hanaretamae.kaede.desktop

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.ExperimentalPathApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.Assume.assumeTrue

class LinuxOpenerTest {
    @Test
    fun restoresTheEnvironmentTheLauncherRecorded() {
        val environment = mutableMapOf(
            "PATH" to "/app/bin:/usr/bin",
            "KAEDE_HOST_PATH" to "/usr/bin",
            "LD_LIBRARY_PATH" to "/app/lib",
            "KAEDE_HOST_LD_LIBRARY_PATH" to "",
            "GST_PLUGIN_SYSTEM_PATH_1_0" to "/app/gst",
            "KAEDE_HOST_GST_PLUGIN_SYSTEM_PATH_1_0" to "/host/gst",
            "HOME" to "/home/fictional",
        )

        restoreLinuxHostEnvironment(environment)

        assertEquals(
            mapOf(
                "PATH" to "/usr/bin",
                "GST_PLUGIN_SYSTEM_PATH_1_0" to "/host/gst",
                "HOME" to "/home/fictional",
            ),
            environment,
        )
    }

    @Test
    fun leavesTheEnvironmentAloneWithoutTheLauncher() {
        val environment = mutableMapOf("PATH" to "/usr/bin", "LD_LIBRARY_PATH" to "/dev/lib")

        restoreLinuxHostEnvironment(environment)

        assertEquals(mapOf("PATH" to "/usr/bin", "LD_LIBRARY_PATH" to "/dev/lib"), environment)
    }

    @OptIn(ExperimentalPathApi::class)
    @Test
    fun findsOnlyExecutableFilesOnThePath() {
        // The PATH lookup runs only on Linux; the test needs POSIX permissions and ':' separators.
        assumeTrue(
            "Requires POSIX file permissions",
            "posix" in FileSystems.getDefault().supportedFileAttributeViews(),
        )
        val root = Files.createTempDirectory("kaede-opener")
        try {
            val first = root.resolve("first").createDirectory()
            val second = root.resolve("second").createDirectory()
            Files.createFile(first.resolve("gio"))
            val executable = Files.createFile(
                second.resolve("gio"),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )

            assertEquals(executable, linuxExecutable("gio", "::$first:$second"))
            assertNull(linuxExecutable("missing", "$first:$second"))
            assertNull(linuxExecutable("gio", null))
            assertFalse(linuxExecutable("gio", "$first") != null)
        } finally {
            root.deleteRecursively()
        }
    }
}
