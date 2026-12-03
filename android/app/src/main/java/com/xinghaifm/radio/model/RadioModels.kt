package com.xinghaifm.radio.model

enum class RegionCode(val id: String, val label: String, val desc: String = "") {
    ALL("all", "全部地区"),
    MAINLAND("mainland", "中国大陆", "京沪穗深与国风民乐"),
    HONGKONG("hongkong", "香港", "港台 RTHK 与粤语经典"),
    TAIWAN("taiwan", "台湾", "台北独立民谣与流行网"),
    NEWS("news", "新闻时事", "央广 · 港台 · 第一财经直播"),
    SOUTHEAST_ASIA("southeast_asia", "新马华语", "988 · MY · YES 933"),
    AMERICAS_OCEANIA("americas_oceania", "北美澳新", "温哥华 · 多伦多 · 悉尼"),
    GLOBAL_NET("global_net", "全球网络", "320K 高清华语与粤语流"),
    MACAU("macau", "澳门", "珠澳双城与怀旧金曲");

    companion object {
        val mobileCards: List<RegionCode> = listOf(
            MAINLAND,
            HONGKONG,
            TAIWAN,
            NEWS,
            SOUTHEAST_ASIA,
            AMERICAS_OCEANIA,
            GLOBAL_NET,
            MACAU,
        )
    }
}

enum class GenreCategory(val id: String, val label: String) {
    ALL("all", "全部曲风"),
    POP("pop", "华语流行"),
    CANTOPOP("cantopop", "粤语金曲"),
    CLASSIC("classic", "怀旧金曲"),
    INDIE("indie", "民谣独立"),
    JAZZ("jazz", "都市爵士"),
    GUOFENG("guofeng", "国风民乐"),
    NEWS("news", "新闻资讯"),
}

data class ProgramSlot(
    val time: String,
    val title: String,
    val host: String,
)

data class RadioStation(
    val id: String,
    val name: String,
    val subtitle: String,
    val frequency: String,
    val frequencyNum: Float,
    val region: RegionCode,
    val city: String,
    val genre: GenreCategory,
    val language: String,
    val streamUrl: String,
    val fallbackUrl: String? = null,
    val fallbackCodec: String? = null,
    val fallbackBitrate: Int? = null,
    val fallbackIsHls: Boolean? = null,
    val isHls: Boolean = false,
    val codec: String,
    val bitrate: Int,
    val description: String,
    val currentProgram: String,
    val artworkKey: String? = null,
    val featured: Boolean = false,
    val schedule: List<ProgramSlot> = emptyList(),
)

enum class PlaybackStatus {
    IDLE,
    CONNECTING,
    PLAYING,
    PAUSED,
    ERROR,
}

enum class SourceMode {
    RADIO,
    LOCAL,
    WEBDAV,
}

val SourceMode.isTrackMode: Boolean
    get() = this == SourceMode.LOCAL || this == SourceMode.WEBDAV

enum class LibrarySubTab(val id: String, val label: String) {
    LOCAL("local", "本地曲库"),
    REMOTE("remote", "远程 WebDAV"),
}

enum class TrackSource {
    LOCAL,
    WEBDAV,
}

enum class EqPreset(val id: String, val label: String) {
    BALANCED("balanced", "均衡调音"),
    BASS("bass", "低音增强"),
    VOCAL("vocal", "人声清亮"),
    FLAT("flat", "原声直通"),
}

enum class ThemePreference(val id: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "日间玻璃"),
    DARK("dark", "柔雾深灰"),
}

data class AudioTrack(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val extension: String = "",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val uri: String,
    val folderLabel: String = "",
    val source: TrackSource,
)

data class LocalFolderEntry(
    val uri: String,
    val label: String,
)

data class WebDavEntry(
    val id: String,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val extension: String = "",
    val streamUrl: String = "",
    val title: String = name,
    val artist: String = "",
) {
    fun toAudioTrack(): AudioTrack = AudioTrack(
        id = id,
        title = title,
        artist = artist,
        extension = extension,
        sizeBytes = sizeBytes,
        uri = streamUrl,
        folderLabel = path.substringBeforeLast('/', "").trim('/').ifBlank { "WebDAV" },
        source = TrackSource.WEBDAV,
    )
}

data class WebDavConnection(
    val serverUrl: String,
    val basePath: String,
    val username: String,
    val password: String,
)
