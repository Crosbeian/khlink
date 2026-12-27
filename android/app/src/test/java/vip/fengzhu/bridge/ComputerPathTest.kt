package vip.fengzhu.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComputerPathTest {
    private val cwd = "D:\\work\\khlink"

    @Test
    fun absoluteAndEncodedPaths() {
        assertEquals("I:\\a\\b.md", computerPathFromLink("I:\\a\\b.md", cwd))
        assertEquals("I:\\a\\b.md", computerPathFromLink("/I:/a/b.md", cwd))
        assertEquals("I:\\a\\b c.md", computerPathFromLink("file:///I:/a/b%20c.md", cwd))
        assertEquals("C:\\Users\\me\\视频.mp4", computerPathFromLink("C:/Users/me/%E8%A7%86%E9%A2%91.mp4", cwd))
    }

    @Test
    fun relativePathsAndLineMarkers() {
        assertEquals("D:\\work\\khlink\\src\\a.ts", computerPathFromLink("src/a.ts:42", cwd))
        assertEquals("D:\\work\\khlink\\src\\a.ts", computerPathFromLink("src/a.ts#L42", cwd))
        assertEquals("D:\\work\\b.md", computerPathFromLink("../b.md", cwd))
        assertEquals("D:\\work\\khlink\\README.md", computerPathFromLink("./README.md", cwd))
    }

    @Test
    fun webLinksAndAnchorsAreNotFiles() {
        assertNull(computerPathFromLink("https://example.com/a.png", cwd))
        assertNull(computerPathFromLink("mailto:a@b.c", cwd))
        assertNull(computerPathFromLink("#section", cwd))
        assertNull(computerPathFromLink("src/a.ts", ""))
    }

    @Test
    fun fileNameOfAWindowsPath() {
        assertEquals("b.md", computerFileName("I:\\a\\b.md"))
        assertEquals("b.md", computerFileName("/x/b.md"))
    }

    @Test
    fun macPathsKeepTheirSlashes() {
        val mac = "/Users/me/proj"
        assertEquals("/Users/me/out/a.pdf", computerPathFromLink("/Users/me/out/a.pdf", mac))
        assertEquals("/Users/me/报告 1.pdf", computerPathFromLink("file:///Users/me/%E6%8A%A5%E5%91%8A%201.pdf", mac))
        assertEquals("/Users/me/proj/src/a.ts", computerPathFromLink("src/a.ts:42", mac))
        assertEquals("/Users/me/b.md", computerPathFromLink("../b.md", mac))
        assertEquals("~/Desktop/a.pdf", computerPathFromLink("~/Desktop/a.pdf", mac))
        assertEquals("/Volumes/disk/a.mp4", computerPathFromLink("/Volumes/disk/a.mp4", ""))
        assertNull(computerPathFromLink("https://example.com/Users/a.png", mac))
        // On Windows a leading slash still means the session's folder.
        assertEquals("D:\\work\\khlink\\docs\\a.md", computerPathFromLink("/docs/a.md", cwd))
    }

    @Test
    fun macPathsInRepliesOpenTheSameFile() {
        val mac = "/Users/me/proj"
        val path = "/Users/me/做好的 文件/成片 v1.mp4"
        fun target(md: String) = Regex("\\]\\(([^)]+)\\)").find(md)!!.groupValues[1]
        assertEquals(path, computerPathFromLink(target(linkifyComputerPaths("`$path`")), mac))
        assertEquals(path, computerPathFromLink(target(linkifyLocalFileLinks("[成片](<$path>)")), mac))
        assertEquals(path, computerPathFromLink(target(linkifyLocalFileLinks("```\n$path\n```")), mac))
        assertEquals(path, computerPathFromLink(computerFileUrl(path), mac))
        assertEquals("/Users/me/proj/out/a.xlsx", computerPathFromLink(computerFileUrl("out/a.xlsx"), mac))
        assertEquals("~/a b.pdf", computerPathFromLink(computerFileUrl("~/a b.pdf"), mac))
        assertEquals(path, resolveCitationComputerPath(path, mac))
        // A web route is not a computer file.
        assertEquals("`/api/v1/a.json`", linkifyComputerPaths("`/api/v1/a.json`"))
        assertEquals("```\n/api/v1/a.json\n```", linkifyLocalFileLinks("```\n/api/v1/a.json\n```"))
    }
}
