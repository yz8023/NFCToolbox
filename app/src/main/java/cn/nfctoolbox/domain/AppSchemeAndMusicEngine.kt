package cn.nfctoolbox.domain

import android.content.Context
import android.content.Intent
import android.net.Uri
import cn.nfctoolbox.model.NdefRecordModel
import cn.nfctoolbox.model.ParsedSchemeResult
import cn.nfctoolbox.model.SchemeRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

enum class VinylWriteStyle(val labelZh: String) {
    PURE_SCHEME_DIRECT("纯 Scheme 极速直达播放（无浏览器中转）"),
    SCHEME_PLUS_AAR("Scheme 直达 + 应用包名唤醒双保险（推荐唱片模式）"),
    WEB_UNIVERSAL_LINK("原始 HTTPS 链接（兼容未安装客户端与 iOS）")
}

data class SchemeTestReport(
    val schemeUri: String,
    val packageName: String,
    val syntaxValid: Boolean,
    val appInstalled: Boolean,
    val handlerFound: Boolean,
    val messageZh: String
)

class AppSchemeAndMusicEngine(initialRules: List<SchemeRule>? = null) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    @Volatile
    private var rules: List<SchemeRule> = initialRules ?: defaultBuiltInRules()

    fun getAllRules(): List<SchemeRule> = rules
    fun getMusicVinylPlatforms(): List<String> = rules.filter { it.supportsVinylAutoplay }.map { it.platformName }.distinct()

    fun loadRulesFromJson(jsonContent: String): Result<Int> = runCatching {
        val parsed = json.decodeFromString<List<SchemeRule>>(jsonContent)
        require(parsed.isNotEmpty()) { "Scheme 规则列表不能为空" }
        rules = parsed
        parsed.size
    }

    fun exportCurrentRulesJson(): String = json.encodeToString(rules)

    /** 新增或覆盖自定义单条 Scheme 规则并同步持久化至本地沙盒文件 */
    fun upsertCustomRule(rule: SchemeRule, cacheFile: File? = null) {
        val updated = rules.filterNot { it.ruleId == rule.ruleId } + rule
        rules = updated
        cacheFile?.writeText(exportCurrentRulesJson())
    }

    /** E5：从用户指定的远程 JSON 配置源拉取热更新规则表并缓存到本地文件 */
    suspend fun fetchAndUpdateRulesFromRemoteUrl(remoteJsonUrl: String, localCacheFile: File? = null, timeoutMs: Int = 6000): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URI.create(remoteJsonUrl).toURL().openConnection() as HttpURLConnection).apply {
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    require(conn.responseCode in 200..299) { "HTTP 状态异常: ${conn.responseCode}" }
                    val content = conn.inputStream.bufferedReader().readText()
                    val count = loadRulesFromJson(content).getOrThrow()
                    localCacheFile?.writeText(content)
                    count
                } finally {
                    conn.disconnect()
                }
            }
        }

    fun extractUrlFromShareText(rawInput: String): Pair<String, String> {
        val titleHint = Regex("《(.*?)》").find(rawInput)?.groupValues?.getOrNull(1).orEmpty()
        val urlMatch = Regex("https?://[A-Za-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]+").find(rawInput)
        val cleanUrl = urlMatch?.value?.trimEnd(')', '）', ',', '，', '。', ';') ?: rawInput.trim()
        return cleanUrl to titleHint
    }

    fun expandShortUrlOnline(shortUrl: String, timeoutMs: Int = 4000): Result<String> = runCatching {
        val conn = (URI.create(shortUrl).toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
        }
        try {
            val code = conn.responseCode
            if (code in 300..399) {
                conn.getHeaderField("Location") ?: shortUrl
            } else shortUrl
        } finally {
            conn.disconnect()
        }
    }

    fun parseShareLinkToScheme(rawShareTextOrUrl: String): ParsedSchemeResult? {
        val trimmed = rawShareTextOrUrl.trim()
        if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(trimmed) &&
            !trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)
        ) {
            val matchedPkg = rules.find { trimmed.startsWith(it.schemeTemplate.substringBefore("://") + "://", true) }?.packageName.orEmpty()
            val adhocRule = SchemeRule("custom_scheme", "自定义直达协议", "CUSTOM", matchedPkg, ".*", trimmed)
            return ParsedSchemeResult(adhocRule, "", trimmed, trimmed)
        }

        val (url, titleHint) = extractUrlFromShareText(trimmed)
        for (rule in rules) {
            val match = Regex(rule.regexPattern, RegexOption.IGNORE_CASE).find(url) ?: continue
            val group1 = match.groupValues.getOrElse(1) { "" }
            val generatedScheme = rule.schemeTemplate.replace("{1}", group1)
            val fallback = if (rule.fallbackWebTemplate.isNotBlank()) {
                rule.fallbackWebTemplate.replace("{1}", group1)
            } else url
            return ParsedSchemeResult(
                matchedRule = rule,
                extractedId = group1,
                generatedSchemeUri = generatedScheme,
                fallbackWebUrl = fallback,
                extractedTitleHint = titleHint
            )
        }
        return null
    }

    fun buildMusicVinylRecords(
        rawShareTextOrUrl: String,
        style: VinylWriteStyle = VinylWriteStyle.SCHEME_PLUS_AAR
    ): Result<List<NdefRecordModel>> = runCatching {
        val parsed = parseShareLinkToScheme(rawShareTextOrUrl)
        if (parsed == null) {
            val (fallbackUrl, _) = extractUrlFromShareText(rawShareTextOrUrl)
            require(fallbackUrl.startsWith("http", ignoreCase = true)) { "未能识别该音乐链接，请检查分享地址或先展开短链接" }
            return@runCatching listOf(NdefRecordModel.AudioLink(fallbackUrl, "音乐分享"))
        }
        when (style) {
            VinylWriteStyle.PURE_SCHEME_DIRECT -> listOf(
                NdefRecordModel.CustomLocationUri(parsed.generatedSchemeUri, "${parsed.matchedRule.platformName}唱片直达")
            )
            VinylWriteStyle.SCHEME_PLUS_AAR -> listOf(
                NdefRecordModel.AppLaunch(
                    packageName = parsed.matchedRule.packageName,
                    customSchemeUri = parsed.generatedSchemeUri,
                    includeAar = parsed.matchedRule.packageName.isNotBlank()
                )
            )
            VinylWriteStyle.WEB_UNIVERSAL_LINK -> listOf(
                NdefRecordModel.AudioLink(parsed.fallbackWebUrl, parsed.matchedRule.platformName)
            )
        }
    }

    fun testSchemeOnDevice(context: Context, schemeUri: String, packageName: String = "", launchNow: Boolean = false): SchemeTestReport {
        val uri = runCatching { Uri.parse(schemeUri) }.getOrNull()
        if (uri == null || uri.scheme.isNullOrBlank()) {
            return SchemeTestReport(schemeUri, packageName, false, false, false, "Scheme 语法无效：$schemeUri")
        }
        val pm = context.packageManager
        val appInstalled = if (packageName.isBlank()) true else {
            runCatching { pm.getPackageInfo(packageName, 0); true }.getOrDefault(false)
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val handlers = pm.queryIntentActivities(intent, 0)
        val handlerFound = handlers.isNotEmpty()

        if (launchNow) {
            runCatching { context.startActivity(intent) }.onFailure {
                return SchemeTestReport(schemeUri, packageName, true, appInstalled, handlerFound, "拉起失败：${it.message}")
            }
        }
        val msg = when {
            handlerFound -> "验证通过：本机已安装支持该 Scheme 的应用，一碰即可直接打开"
            appInstalled -> "目标应用已安装，但系统受可见性限制未枚举出 Activity，可点击实测拉起确认"
            else -> "本机尚未安装对应客户端 ($packageName)，写入卡片后在装有该应用的手机上可正常触发"
        }
        return SchemeTestReport(schemeUri, packageName, true, appInstalled, handlerFound, msg)
    }

    companion object {
        fun defaultBuiltInRules(): List<SchemeRule> = listOf(
            SchemeRule("netease_song", "网易云音乐", "MUSIC", "com.netease.cloudmusic", "(?:music\\.163\\.com|163cn\\.tv).*?(?:song\\?id=|song/|/m/song\\?.*?id=)(\\d+)", "orpheus://song/{1}?autoplay=1", "https://music.163.com/#/song?id={1}", "https://y.music.163.com/m/song?id=186016", "orpheus://song/186016?autoplay=1", true),
            SchemeRule("netease_playlist", "网易云音乐", "MUSIC", "com.netease.cloudmusic", "music\\.163\\.com.*?(?:playlist\\?id=|playlist/)(\\d+)", "orpheus://playlist/{1}", "https://music.163.com/#/playlist?id={1}", "https://music.163.com/playlist?id=24381616", "orpheus://playlist/24381616", true),
            SchemeRule("netease_album", "网易云音乐", "MUSIC", "com.netease.cloudmusic", "music\\.163\\.com.*?(?:album\\?id=|album/)(\\d+)", "orpheus://album/{1}", "https://music.163.com/#/album?id={1}", "https://music.163.com/album?id=18905", "orpheus://album/18905", true),
            SchemeRule("qqmusic_songmid", "QQ音乐", "MUSIC", "com.tencent.qqmusic", "y\\.qq\\.com.*?(?:songDetail/|songmid=)([0-9A-Za-z]+)", "qqmusic://qq.com/media/playSonglist?p=%7B%22song%22%3A%5B%7B%22songmid%22%3A%22{1}%22%7D%5D%2C%22action%22%3A%22play%22%7D", "https://y.qq.com/n/ryqq/songDetail/{1}", "https://y.qq.com/n/ryqq/songDetail/0039MnYb0qxYhV", "qqmusic://qq.com/media/playSonglist?p=%7B%22song%22%3A%5B%7B%22songmid%22%3A%220039MnYb0qxYhV%22%7D%5D%2C%22action%22%3A%22play%22%7D", true),
            SchemeRule("qqmusic_songid", "QQ音乐", "MUSIC", "com.tencent.qqmusic", "(?:y\\.qq\\.com|c\\.y\\.qq\\.com).*?(?:songid=|id=)(\\d+)", "qqmusic://qq.com/media/playSonglist?p=%7B%22song%22%3A%5B%7B%22songid%22%3A%22{1}%22%7D%5D%2C%22action%22%3A%22play%22%7D", "https://i.y.qq.com/v8/playsong.html?songid={1}", "https://i.y.qq.com/v8/playsong.html?songid=97773", "qqmusic://qq.com/media/playSonglist?p=%7B%22song%22%3A%5B%7B%22songid%22%3A%2297773%22%7D%5D%2C%22action%22%3A%22play%22%7D", true),
            SchemeRule("kugou_song", "酷狗音乐", "MUSIC", "com.kugou.android", "kugou\\.com.*?(?:hash=|mixsong/)([0-9A-Za-z]+)", "kugou://start.weixin?{\"cmd\":202,\"hash\":\"{1}\"}", "https://www.kugou.com/mixsong/{1}.html", "https://www.kugou.com/song/#hash=8C3B2A1D99EE0011", "kugou://start.weixin?{\"cmd\":202,\"hash\":\"8C3B2A1D99EE0011\"}", true),
            SchemeRule("kugou_youth", "酷狗概念版/青春版", "MUSIC", "com.kugou.android.lite", "lite\\.kugou\\.com.*?(?:hash=|id=)([0-9A-Za-z]+)", "kugoulite://start.weixin?hash={1}", "https://lite.kugou.com/song?id={1}", "https://lite.kugou.com/song?id=123456", "kugoulite://start.weixin?hash=123456", true),
            SchemeRule("qishui_track", "汽水音乐", "MUSIC", "com.luna.music", "(?:qishui\\.douyin\\.com|luna\\.music).*?(?:track_id=|share/track/)(\\d+)", "luna://luna.music/playing?track_id={1}&auto_play=1", "https://qishui.douyin.com/s/?track_id={1}", "https://qishui.douyin.com/s/share/track/7123456789012345678", "luna://luna.music/playing?track_id=7123456789012345678&auto_play=1", true),
            SchemeRule("kuwo_play", "酷我音乐", "MUSIC", "cn.kuwo.player", "kuwo\\.cn.*?(?:play_detail/|rid=|mid=)(\\d+)", "kuwo://play?play_all=1&musicrid=MUSIC_{1}", "https://www.kuwo.cn/play_detail/{1}", "https://www.kuwo.cn/play_detail/228908", "kuwo://play?play_all=1&musicrid=MUSIC_228908", true),
            SchemeRule("apple_music", "Apple Music", "MUSIC", "com.apple.android.music", "https?://(music\\.apple\\.com/[^\\s\"']+)", "music://{1}", "https://{1}", "https://music.apple.com/cn/album/fantasy/1440912345?i=1440912350", "music://music.apple.com/cn/album/fantasy/1440912345?i=1440912350", true),
            SchemeRule("huawei_music", "华为音乐", "MUSIC", "com.android.mediacenter", "(?:music\\.dbankcloud\\.cn|vmall\\.com/music).*?(?:contentId=|songId=)([0-9A-Za-z_]+)", "hwmediacenter://com.android.mediacenter/play?contentId={1}", "https://music.dbankcloud.cn/#/song?contentId={1}", "https://music.dbankcloud.cn/#/song?contentId=99887766", "hwmediacenter://com.android.mediacenter/play?contentId=99887766", true),
            SchemeRule("bilibili_audio", "哔哩哔哩音频", "MUSIC", "tv.danmaku.bili", "bilibili\\.com/audio/au(\\d+)", "bilibili://music/detail/{1}", "https://www.bilibili.com/audio/au{1}", "https://www.bilibili.com/audio/au302918", "bilibili://music/detail/302918", true),
            SchemeRule("bilibili_video", "哔哩哔哩", "VIDEO_SOCIAL", "tv.danmaku.bili", "bilibili\\.com/video/(BV[0-9A-Za-z]+)", "bilibili://video/{1}", "https://www.bilibili.com/video/{1}", "https://www.bilibili.com/video/BV1GJ411x7h7", "bilibili://video/BV1GJ411x7h7", true),
            SchemeRule("bilibili_live", "哔哩哔哩直播", "VIDEO_SOCIAL", "tv.danmaku.bili", "live\\.bilibili\\.com/(\\d+)", "bilibili://live/{1}", "https://live.bilibili.com/{1}", "https://live.bilibili.com/21452505", "bilibili://live/21452505", false),
            SchemeRule("ximalaya_sound", "喜马拉雅", "MUSIC", "com.ximalaya.ting.android", "ximalaya\\.com.*?(?:sound/|track_id=)(\\d+)", "iting://open?msg_type=14&track_id={1}", "https://www.ximalaya.com/sound/{1}", "https://www.ximalaya.com/sound/56789012", "iting://open?msg_type=14&track_id=56789012", true),
            SchemeRule("kuaishou_work", "快手", "VIDEO_SOCIAL", "com.smile.gifmaker", "(?:kuaishou\\.com|chenzhongtech\\.com).*?(?:short-video/|photoId=)([0-9A-Za-z_\\-]+)", "kwai://work/{1}", "https://www.kuaishou.com/short-video/{1}", "https://www.kuaishou.com/short-video/3x89abcdef123", "kwai://work/3x89abcdef123", true),
            SchemeRule("xiaohongshu_note", "小红书", "VIDEO_SOCIAL", "com.xingin.xhs", "xiaohongshu\\.com/(?:explore|discovery/item)/([0-9a-fA-F]+)", "xhsdiscover://item/{1}", "https://www.xiaohongshu.com/explore/{1}", "https://www.xiaohongshu.com/explore/65a1b2c3000000001e02f3a4", "xhsdiscover://item/65a1b2c3000000001e02f3a4", false),
            SchemeRule("douyin_video", "抖音", "VIDEO_SOCIAL", "com.ss.android.ugc.aweme", "(?:douyin\\.com|iesdouyin\\.com)/(?:video/|share/video/)(\\d+)", "snssdk1128://aweme/detail/{1}", "https://www.douyin.com/video/{1}", "https://www.douyin.com/video/7321098765432101234", "snssdk1128://aweme/detail/7321098765432101234", false),
            SchemeRule("zhihu_answer", "知乎回答", "CONTENT", "com.zhihu.android", "zhihu\\.com/question/\\d+/answer/(\\d+)", "zhihu://answers/{1}", "https://www.zhihu.com/answer/{1}", "https://www.zhihu.com/question/19550225/answer/234567890", "zhihu://answers/234567890", false),
            SchemeRule("zhihu_question", "知乎", "CONTENT", "com.zhihu.android", "zhihu\\.com/question/(\\d+)", "zhihu://questions/{1}", "https://www.zhihu.com/question/{1}", "https://www.zhihu.com/question/19550225", "zhihu://questions/19550225", false),
            SchemeRule("taobao_item", "淘宝", "SHOPPING", "com.taobao.taobao", "(?:taobao\\.com|tmall\\.com).*?[?&]id=(\\d+)", "taobao://item.taobao.com/item.htm?id={1}", "https://item.taobao.com/item.htm?id={1}", "https://item.taobao.com/item.htm?id=678901234567", "taobao://item.taobao.com/item.htm?id=678901234567", false),
            SchemeRule("xiaohongshu_user", "小红书主页", "VIDEO_SOCIAL", "com.xingin.xhs", "xiaohongshu\\.com/user/profile/([0-9a-fA-F]+)", "xhsdiscover://user/{1}", "https://www.xiaohongshu.com/user/profile/{1}", "https://www.xiaohongshu.com/user/profile/5f12d8cf0000000001004c15", "xhsdiscover://user/5f12d8cf0000000001004c15", false),
            SchemeRule("weibo_user", "微博主页", "VIDEO_SOCIAL", "com.sina.weibo", "weibo\\.(?:com|cn)/(?:u/|profile/)(\\d+)", "sinaweibo://userinfo?uid={1}", "https://weibo.com/u/{1}", "https://weibo.com/u/1669879400", "sinaweibo://userinfo?uid=1669879400", false),
            SchemeRule("bilibili_space", "哔哩哔哩主页", "VIDEO_SOCIAL", "tv.danmaku.bili", "space\\.bilibili\\.com/(\\d+)", "bilibili://space/{1}", "https://space.bilibili.com/{1}", "https://space.bilibili.com/946974", "bilibili://space/946974", false),
            SchemeRule("kuaishou_profile", "快手主页", "VIDEO_SOCIAL", "com.smile.gifmaker", "(?:kuaishou\\.com/profile/|userId=)([0-9A-Za-z_\\-]+)", "kwai://profile/{1}", "https://www.kuaishou.com/profile/{1}", "https://www.kuaishou.com/profile/3x89abcdef", "kwai://profile/3x89abcdef", false),
            SchemeRule("netease_user", "网易云主页", "MUSIC", "com.netease.cloudmusic", "music\\.163\\.com.*?user/home\\?.*?id=(\\d+)", "orpheus://user/{1}", "https://music.163.com/#/user/home?id={1}", "https://music.163.com/#/user/home?id=32953014", "orpheus://user/32953014", false),
            SchemeRule("netease_artist", "网易云歌手主页", "MUSIC", "com.netease.cloudmusic", "music\\.163\\.com.*?artist(?:\\?id=|/)(\\d+)", "orpheus://artist/{1}", "https://music.163.com/#/artist?id={1}", "https://music.163.com/#/artist?id=6452", "orpheus://artist/6452", true),
            SchemeRule("qqmusic_singer", "QQ音乐歌手主页", "MUSIC", "com.tencent.qqmusic", "y\\.qq\\.com/n/ryqq/singer/([0-9A-Za-z]+)", "qqmusic://qq.com/ui/openUrl?p=%7B%22url%22%3A%22https%3A%2F%2Fy.qq.com%2Fn%2Fryqq%2Fsinger%2F{1}%22%7D", "https://y.qq.com/n/ryqq/singer/{1}", "https://y.qq.com/n/ryqq/singer/0025NhlN2yWrP4", "qqmusic://qq.com/ui/openUrl?p=%7B%22url%22%3A%22https%3A%2F%2Fy.qq.com%2Fn%2Fryqq%2Fsinger%2F0025NhlN2yWrP4%22%7D", true),
            SchemeRule("bodian_playlist", "波点音乐", "MUSIC", "cn.wenyu.bodian", "kuwo\\.cn/m/bodian/.*?playlistId=(\\d+)", "bodian://playlist?id={1}", "https://h5app.kuwo.cn/m/bodian/collection.html?playlistId={1}", "https://h5app.kuwo.cn/m/bodian/collection.html?playlistId=123456", "bodian://playlist?id=123456", true),
            SchemeRule("amap_poi", "高德地图", "MAP", "com.autonavi.minimap", "amap\\.com/place/([0-9A-Za-z]+)", "amapuri://poi/detail?poiid={1}&sourceApplication=nfctoolbox", "https://www.amap.com/place/{1}", "https://www.amap.com/place/B000A83M61", "amapuri://poi/detail?poiid=B000A83M61&sourceApplication=nfctoolbox", false),
            SchemeRule("baidumap_marker", "百度地图", "MAP", "com.baidu.BaiduMap", "map\\.baidu\\.com.*?(?:latlng=|location=)([0-9.]+,[0-9.]+)", "baidumap://map/marker?location={1}&title=NFC目标点&src=cn.nfctoolbox", "https://map.baidu.com/", "https://api.map.baidu.com/marker?location=39.915,116.404", "baidumap://map/marker?location=39.915,116.404&title=NFC目标点&src=cn.nfctoolbox", false),
            SchemeRule("weibo_status", "微博", "VIDEO_SOCIAL", "com.sina.weibo", "weibo\\.(?:com|cn)/(?:\\d+/|detail/)([0-9A-Za-z]+)", "sinaweibo://detail?mblogid={1}", "https://m.weibo.cn/detail/{1}", "https://m.weibo.cn/detail/4987654321098765", "sinaweibo://detail?mblogid=4987654321098765", false)
        )
    }
}
