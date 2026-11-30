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
        assertEquals("https://www.twitch.tv/videos/1", Links.find("10:0012:00https://www.twitch.tv/videos/1")?.url)
        assertEquals("https://youtu.be/abc", Links.find("(veja: https://youtu.be/abc).")?.url)
    }

    @Test
    fun addsSchemeWhenMissing() {
        assertEquals("https://youtu.be/abc", Links.parse("  youtu.be/abc ")?.url)
    }
}

class UpdatesTest {
    @Test
    fun comparesVersionsNumerically() {
        assertTrue(Updates.isNewer("v0.2.0", "0.1.0"))
        assertTrue(Updates.isNewer("v0.10.0", "0.9.3"))
        assertTrue(Updates.isNewer("v1.0", "0.9.9"))
        assertTrue(!Updates.isNewer("v0.2.0", "0.2.0"))
        assertTrue(!Updates.isNewer("v0.2.0", "0.2.0-debug"))
        assertTrue(!Updates.isNewer("v0.1.9", "0.2.0"))
    }

    @Test
    fun picksApkForPreferredAbi() {
        val assets = listOf("Snupitube-0.2.0-arm64-v8a.apk", "Snupitube-0.2.0-armeabi-v7a.apk", "Snupitube-0.2.0-x86_64.apk")
        assertEquals("Snupitube-0.2.0-arm64-v8a.apk", Updates.pickApk(assets, listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("Snupitube-0.2.0-armeabi-v7a.apk", Updates.pickApk(assets, listOf("armeabi-v7a", "armeabi")))
        assertNull(Updates.pickApk(assets, listOf("mips")))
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
    fun fullVodSkipsEmbeddingButSectionKeepsMetadata() {
        val full = YtDlpArgs.build(request("https://www.twitch.tv/videos/1", OutputFormat.MP4), "out")
        assertTrue("--embed-metadata" !in full && "--embed-chapters" !in full)
        val part = YtDlpArgs.build(request("https://www.twitch.tv/videos/1", OutputFormat.MP4, TimeRange(0, 60)), "out")
        assertTrue("--embed-metadata" in part && "--embed-chapters" !in part)
        val video = YtDlpArgs.build(request("https://youtu.be/a", OutputFormat.MP4), "out")
        assertTrue("--embed-chapters" in video)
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
    fun qualityLimitsVideoButNotAudio() {
        val video = YtDlpArgs.build(DownloadRequest(Links.parse("https://youtu.be/a")!!, OutputFormat.MP4, quality = Quality.P720), "o")
        assertTrue(video.windowed(2).any { it == listOf("-S", "res:720") })
        val best = YtDlpArgs.build(request("https://youtu.be/a", OutputFormat.MP4), "o")
        assertTrue("-S" !in best)
        val audio = DownloadRequest(Links.parse("https://youtu.be/a")!!, OutputFormat.MP3, quality = Quality.P480)
        assertTrue("-S" !in YtDlpArgs.build(audio, "o"))
        // Qualidade não muda o jobId do áudio, mas muda o do vídeo.
        assertEquals(request("https://youtu.be/a", OutputFormat.MP3).jobId, audio.jobId)
        assertTrue(request("https://youtu.be/a", OutputFormat.MP4).jobId !=
            DownloadRequest(Links.parse("https://youtu.be/a")!!, OutputFormat.MP4, quality = Quality.P720).jobId)
    }

    @Test
    fun hlsCutKeepsOnlySegmentsOfTheRange() {
        val url = "https://cdn.example/vod/480p30/index-dvr.m3u8?token=x"
        val playlist = "#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-TARGETDURATION:10\n#EXT-X-PLAYLIST-TYPE:EVENT\n" +
            "#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-TWITCH-TOTAL-SECS:34.000\n#EXT-X-MAP:URI=\"init-0.mp4\"\n" +
            "#EXTINF:10.000,\n0.mp4\n#EXTINF:4.000,\n1.mp4\n#EXTINF:10.000,\n2.mp4\n#EXTINF:10.000,\n3.mp4\n#EXT-X-ENDLIST\n"
        // 10 + 4 = 14: o segundo 20 cai no segmento 2, 6 s depois do começo dele; o 30 ainda está no 3.
        val cut = Hls.cut(playlist, url, TimeRange(20, 30))!!
        assertEquals(6.0, cut.offsetSeconds)
        assertEquals(10L, cut.durationSeconds)
        assertEquals(
            "#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-TARGETDURATION:10\n#EXT-X-MEDIA-SEQUENCE:2\n#EXT-X-PLAYLIST-TYPE:VOD\n" +
                "#EXT-X-MAP:URI=\"https://cdn.example/vod/480p30/init-0.mp4\"\n" +
                "#EXTINF:10.000,\nhttps://cdn.example/vod/480p30/2.mp4\n" +
                "#EXTINF:10.000,\nhttps://cdn.example/vod/480p30/3.mp4\n#EXT-X-ENDLIST\n",
            cut.playlist,
        )
        assertEquals(5.0, Hls.cut(playlist, url, TimeRange(5, 8))!!.offsetSeconds)
        assertNull(Hls.cut(playlist, url, TimeRange(60, 70)))
        assertEquals("https://cdn.example/x/1.ts", Hls.resolve(url, "/x/1.ts"))
    }

    @Test
    fun hlsCutReplacesDownloadSections() {
        val req = request("https://www.twitch.tv/videos/1", OutputFormat.MP4, TimeRange(600, 720))
        assertTrue(YtDlpArgs.needsHlsCut(req))
        val args = YtDlpArgs.build(req, "o", HlsCut("#EXTM3U\n", 0.0, 120), infoJson = "o/info.json")
        assertTrue("--download-sections" !in args)
        assertTrue(args.windowed(2).any { it == listOf("--downloader", "m3u8:ffmpeg") })
        assertTrue(args.windowed(2).any { it == listOf("--downloader-args", "ffmpeg_o:-ss 0.0 -t 120") })
        assertEquals(listOf("--load-info-json", "o/info.json"), args.takeLast(2))
        assertTrue("--embed-chapters" !in args)
        // YouTube continua com --download-sections.
        assertTrue(!YtDlpArgs.needsHlsCut(request("https://youtu.be/a", OutputFormat.MP4, TimeRange(1, 2))))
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
