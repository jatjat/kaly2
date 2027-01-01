import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks the Cloud Run settings that ci.yml starts kaly2 with, for previews and for the live site. */
class DeploySettingsTest {
    private val CLOUD_RUN_DISK_LIMIT_GI = 100
    // A deploy tests the new version while visitors still get the old one
    private val LIVE_VERSIONS = 2
    // After a push to a branch, the servers with its preview's old version can stay on for 15 minutes. Nobody can
    // open them, but they keep their disks, so there has to be room for them next to the live servers
    private val OLD_PREVIEW_SERVERS = 20

    private val ci = File(".github/workflows/ci.yml").readText()

    private val sizes = Regex("""size=\(([^)]*)\)""").findAll(ci).map { it.groupValues[1].trim().replace(Regex("""\s+"""), " ") }
        .filter { it.contains("--memory") }.toList()

    private fun setting(size: String, name: String) =
        Regex("""\b$name[ =]"?(\w+)""").find(size)?.groupValues?.get(1) ?: throw AssertionError("no $name in: $size")

    private fun disk(size: String) = setting(size.substringAfter("ephemeral-disk"), "size")

    @Test
    fun previewsAndTheLiveSiteGetTheSameServerExceptForTheDisk() {
        assertEquals("kaly2 is deployed as a preview and live", 2, sizes.size)
        val (preview, live) = sizes.map { it.replace("size=${disk(it)}", "") }
        assertEquals("apart from the disk, the sizes in ci.yml have to be the same", preview, live)
    }

    @Test
    fun theDatabaseIsOnADiskThatFitsTheQuota() {
        assertTrue("the database is in the home folder, /root, which is in memory unless a disk is there",
            sizes.all { it.contains("type=ephemeral-disk") && it.contains("mount-path=/root") })
        val (previewDisk, liveDisk) = sizes.map { disk(it).removeSuffix("Gi").toInt() }
        // --max only limits the servers that visitors get. Cloud Run doesn't count previews for it
        val liveServers = LIVE_VERSIONS * setting(sizes[1], "max").toInt()
        val needed = liveServers * liveDisk + OLD_PREVIEW_SERVERS * previewDisk
        assertTrue("$liveServers live servers with $liveDisk GB disks and $OLD_PREVIEW_SERVERS old preview servers with " +
            "$previewDisk GB disks need $needed GB, and Cloud Run allows $CLOUD_RUN_DISK_LIMIT_GI", needed <= CLOUD_RUN_DISK_LIMIT_GI)
    }
}
