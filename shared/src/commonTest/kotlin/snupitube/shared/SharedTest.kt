package snupitube.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinksTest {
    @Test
    fun detectsPlatforms() {
        val cases = mapOf(
            "https://www.youtube.com/watch?v=abc" to Platform.YOUTUBE,
            "https://youtu.be/abc" to Platform.YOUTUBE,
            "https://m.youtube.com/shorts/abc" to Platform.YOUTUBE,
            "https://vm.tiktok.com/ZM123/" to Platform.TIKTOK,
            "https://www.instagram.com/reel/abc/" to Platform.INSTAGRAM,
            "https://fb.watch/abc/" to Platform.FACEBOOK,
            "https://www.twitch.tv/videos/123" to Platform.TWITCH,
        )
        cases.forEach { (url, platform) -> assertEquals(platform, Links.parse(url)?.platform, url) }
    }

    @Test
    fun detectsTwitchKinds() {
        assertEquals(ContentKind.TWITCH_VOD, Links.parse("https://www.twitch.tv/videos/123")?.kind)
        assertEquals(ContentKind.TWITCH_CLIP, Links.parse("https://clips.twitch.tv/NomeDoClipe")?.kind)
        assertEquals(ContentKind.TWITCH_CLIP, Links.parse("https://www.twitch.tv/canal/clip/NomeDoClipe")?.kind)
        assertNull(Links.parse("https://www.twitch.tv/canal"), "live/canal não é suportado")
    }

    @Test
    fun rejectsLookalikesAndOtherSites() {
        assertNull(Links.parse("https://notyoutube.com/watch?v=abc"))
        assertNull(Links.parse("https://evil.com/?u=youtube.com"))
        assertNull(Links.parse("https://youtube.com.evil.com/x"))
    }

    @Test
    fun findsLinkInsideSharedText() {
        val shared = "Olha esse vídeo! https://vm.tiktok.com/ZM123/ #fyp"
        assertEquals("https://vm.tiktok.com/ZM123/", Links.find(shared)?.url)
        assertEquals(Platform.YOUTUBE, Links.find("youtu.be/abc")?.platform)
        assertNull(Links.find("só texto, sem link"))
    }

    @Test
    fun addsSchemeWhenMissing() {
        assertEquals("https://youtu.be/abc", Links.parse("  youtu.be/abc ")?.url)
    }
}

class TimeRangeTest {
    @Test
    fun parsesFormats() {
        assertEquals(TimeRange(600, 750), TimeRange.parse("00:10:00-00:12:30"))
        assertEquals(TimeRange(90, 120), TimeRange.parse("1:30-2:00"))
        assertEquals(TimeRange(5, 10), TimeRange.parse("5-10"))
    }

    @Test
    fun rejectsInvalid() {
        listOf("10-5", "1:75-2:00", "abc", "1-2-3", "-5").forEach { assertNull(TimeRange.parse(it), it) }
    }
}

class YtDlpArgsTest {
    private fun request(url: String, format: OutputFormat, section: TimeRange? = null) =
        DownloadRequest(Links.parse(url)!!, format, section)

    @Test
    fun mp4AvoidsVp9Av1AndRemuxes() {
        val args = YtDlpArgs.build(request("https://youtu.be/abc", OutputFormat.MP4), "out")
        assertTrue(args.windowed(2).any { it == listOf("--remux-video", "mp4") })
        assertTrue(args[args.indexOf("-f") + 1].startsWith("bv*[vcodec!~=?'^(vp|av0)']"))
        assertEquals("https://youtu.be/abc", args.last())
    }

    @Test
    fun oggUsesVorbis() {
        val args = YtDlpArgs.build(request("https://youtu.be/abc", OutputFormat.OGG), "out")
        assertTrue(args.windowed(2).any { it == listOf("--audio-format", "vorbis") })
    }

    @Test
    fun fullVodSkipsEmbeddingButSectionKeepsIt() {
        val full = YtDlpArgs.build(request("https://www.twitch.tv/videos/1", OutputFormat.MP4), "out")
        assertTrue("--embed-metadata" !in full && "--embed-chapters" !in full)
        val part = YtDlpArgs.build(request("https://www.twitch.tv/videos/1", OutputFormat.MP4, TimeRange(0, 60)), "out")
        assertTrue("--embed-metadata" in part && "--embed-chapters" in part)
    }

    @Test
    fun tiktokAudioComesFromTheVideo() {
        val args = YtDlpArgs.build(request("https://www.tiktok.com/@x/video/1", OutputFormat.MP3), "out")
        assertTrue(args[args.indexOf("-f") + 1].startsWith("ba[format_id!=audio]"))
    }

    @Test
    fun jobIdIsStablePerRequest() {
        val a = request("https://youtu.be/abc", OutputFormat.MP4)
        assertEquals(a.jobId, request("https://youtu.be/abc", OutputFormat.MP4).jobId)
        assertTrue(a.jobId != request("https://youtu.be/abc", OutputFormat.MOV).jobId)
        assertTrue(a.jobId != request("https://youtu.be/abc", OutputFormat.MP4, TimeRange(0, 10)).jobId)
    }

    @Test
    fun sectionIsPassed() {
        val args = YtDlpArgs.build(
            request("https://www.twitch.tv/videos/1", OutputFormat.MP4, TimeRange(600, 750)), "out",
        )
        assertTrue(args.windowed(2).any { it == listOf("--download-sections", "*600-750") })
    }

    @Test
    fun warnings() {
        assertEquals(
            listOf(Warning.VERY_SLOW_REENCODE, Warning.LARGE_FILE),
            request("https://www.twitch.tv/videos/1", OutputFormat.WEBM).warnings(),
        )
        assertEquals(emptyList(), request("https://youtu.be/abc", OutputFormat.WEBM).warnings())
        assertEquals(
            listOf(Warning.SLOW_REENCODE),
            request("https://www.twitch.tv/videos/1", OutputFormat.WEBM, TimeRange(0, 60)).warnings(),
        )
    }
}
